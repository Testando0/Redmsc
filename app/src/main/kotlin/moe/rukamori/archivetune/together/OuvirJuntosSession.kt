package moe.rukamori.archivetune.together

import androidx.media3.common.Player
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.chat.ChatRepository
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.utils.isLocalMediaId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue

@Serializable
data class OuvirJuntosParticipant(
    @SerialName("userId") val id: String,
    val name: String = "",
    val isHost: Boolean = false,
)

@Serializable
data class OuvirJuntosTrackState(
    val trackId: String,
    val title: String = "",
    val artist: String = "",
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
)

@Serializable
private data class OuvirJuntosRoom(
    val code: String,
    val participants: List<OuvirJuntosParticipant> = emptyList(),
)

@Serializable
private data class OuvirJuntosEvent(
    val type: String,
    val code: String? = null,
    val room: OuvirJuntosRoom? = null,
    val state: OuvirJuntosTrackState? = null,
    val participants: List<OuvirJuntosParticipant>? = null,
    val serverTime: Long? = null,
    val clientTime: Long? = null,
    val reason: String? = null,
    val error: String? = null,
)

enum class OuvirJuntosPhase { Idle, NeedsChatLogin, Connecting, InRoom }

enum class OuvirJuntosNotice {
    GenericError,
    ConnectionFailed,
    RoomNotFound,
    InvalidCode,
    RoomFull,
    HostLeft,
    RoomClosed,
}

data class OuvirJuntosUiState(
    val phase: OuvirJuntosPhase = OuvirJuntosPhase.Idle,
    val code: String? = null,
    val isHost: Boolean = false,
    val participants: List<OuvirJuntosParticipant> = emptyList(),
    val nowPlaying: OuvirJuntosTrackState? = null,
    val reconnecting: Boolean = false,
    val notice: OuvirJuntosNotice? = null,
)

/**
 * Sessão "Ouvir juntos": sala hospedada no mesmo servidor do chat,
 * reaproveitando o login/token do chat. Vive como singleton para a sala
 * continuar existindo quando a pessoa sai da tela (a música segue tocando).
 *
 * Erros do servidor nunca chegam crus à tela: viram [OuvirJuntosNotice],
 * que a UI traduz para mensagens prontas em pt-BR.
 */
@Singleton
class OuvirJuntosSession @Inject constructor(
    private val chatRepository: ChatRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = HttpClient(OkHttp) {
        install(WebSockets) { pingIntervalMillis = 25_000 }
        install(HttpTimeout) {
            // Mesmo padrão do chat: o servidor hiberna e pode levar dezenas
            // de segundos para acordar na primeira conexão.
            requestTimeoutMillis = 60_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 60_000
        }
    }
    private val baseUrl = BuildConfig.CHAT_SERVER_URL.trimEnd('/')

    // Player e estado da UI são mexidos na thread principal (ExoPlayer exige).
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(OuvirJuntosUiState())
    val state = _state.asStateFlow()

    private var playerConnection: PlayerConnection? = null

    private sealed interface Desired {
        val name: String
        data class Create(override val name: String) : Desired
        data class Join(val code: String, override val name: String) : Desired
    }

    private var desired: Desired? = null
    private var generation = 0
    private var finished = true
    private var connectionJob: Job? = null
    private var hostJob: Job? = null
    private var socket: DefaultWebSocketSession? = null
    private val sendMutex = Mutex()
    private val clock = TogetherClock()

    private var lastGuestTrackId: String? = null
    private var lastGuestStartAt = 0L
    private var lastGuestSeekAt = 0L

    fun attachPlayer(connection: PlayerConnection?) {
        if (connection != null) playerConnection = connection
    }

    /** Chamado ao abrir a tela: sem login no chat, pede para entrar lá primeiro. */
    fun refreshLoginState() {
        val phase = _state.value.phase
        if (phase != OuvirJuntosPhase.Idle && phase != OuvirJuntosPhase.NeedsChatLogin) return
        scope.launch {
            val user = chatRepository.currentUser()
            val current = _state.value
            if (current.phase == OuvirJuntosPhase.Idle || current.phase == OuvirJuntosPhase.NeedsChatLogin) {
                _state.value = current.copy(
                    phase = if (user == null) OuvirJuntosPhase.NeedsChatLogin else OuvirJuntosPhase.Idle,
                )
            }
        }
    }

    fun createRoom() = start(isHost = true, code = null)

    fun joinRoom(code: String) = start(isHost = false, code = code.filter { it.isDigit() })

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    fun leave() {
        val currentSocket = socket
        if (currentSocket != null && _state.value.phase == OuvirJuntosPhase.InRoom) {
            scope.launch {
                sendMutex.withLock {
                    runCatching { currentSocket.send(Frame.Text("""{"type":"together_leave"}""")) }
                }
                runCatching { currentSocket.close() }
            }
        }
        generation++
        finished = true
        desired = null
        connectionJob?.cancel()
        connectionJob = null
        hostJob?.cancel()
        hostJob = null
        socket = null
        lastGuestTrackId = null
        _state.value = OuvirJuntosUiState()
        refreshLoginState()
    }

    private fun start(isHost: Boolean, code: String?) {
        if (_state.value.phase == OuvirJuntosPhase.Connecting || _state.value.phase == OuvirJuntosPhase.InRoom) return
        if (!isHost && (code == null || code.length != 6)) {
            _state.update { it.copy(notice = OuvirJuntosNotice.InvalidCode) }
            return
        }
        scope.launch {
            val user = chatRepository.currentUser()
            val token = chatRepository.sessionToken()
            if (user == null || token.isNullOrBlank()) {
                _state.value = OuvirJuntosUiState(phase = OuvirJuntosPhase.NeedsChatLogin)
                return@launch
            }
            val name = user.displayName.ifBlank { user.username }
            desired = if (isHost) Desired.Create(name) else Desired.Join(code!!, name)
            finished = false
            val gen = ++generation
            _state.value = OuvirJuntosUiState(phase = OuvirJuntosPhase.Connecting, isHost = isHost)
            connectionJob?.cancel()
            connectionJob = scope.launch { runConnectionLoop(gen) }
        }
    }

    private suspend fun runConnectionLoop(gen: Int) {
        var backoffMs = 2_000L
        var everConnected = false
        // Tempo generoso para o servidor acordar na primeira conexão.
        val firstConnectDeadline = System.currentTimeMillis() + 90_000L
        while (gen == generation && !finished) {
            try {
                val token = chatRepository.sessionToken()
                if (token.isNullOrBlank()) {
                    finishToLogin()
                    return
                }
                val websocketUrl = baseUrl
                    .replaceFirst("https://", "wss://")
                    .replaceFirst("http://", "ws://") +
                    "/v1/ws?token=${java.net.URLEncoder.encode(token, Charsets.UTF_8.name())}"
                client.webSocket(urlString = websocketUrl) {
                    socket = this
                    everConnected = true
                    backoffMs = 2_000L
                    if (_state.value.phase == OuvirJuntosPhase.InRoom) {
                        _state.update { it.copy(reconnecting = true) }
                    }
                    sendDesired()
                    val pingJob = launch {
                        while (isActive) {
                            delay(PING_INTERVAL_MS)
                            sendJson(buildJsonObject {
                                put("type", "together_ping")
                                put("clientTime", System.currentTimeMillis())
                            })
                        }
                    }
                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val event = runCatching {
                                    json.decodeFromString<OuvirJuntosEvent>(frame.readText())
                                }.getOrNull()
                                if (event != null) handleEvent(event)
                                if (finished || gen != generation) break
                            }
                        }
                    } finally {
                        pingJob.cancel()
                        if (socket === this) socket = null
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Sem internet, servidor acordando, etc. Só tentamos de novo;
                // nenhum detalhe técnico aparece para a pessoa.
            }
            if (gen != generation || finished) break
            if (!everConnected && System.currentTimeMillis() > firstConnectDeadline) {
                finishWithNotice(OuvirJuntosNotice.ConnectionFailed)
                break
            }
            if (_state.value.phase == OuvirJuntosPhase.InRoom) {
                _state.update { it.copy(reconnecting = true) }
            }
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(15_000L)
        }
    }

    private fun sendDesired() {
        val current = desired ?: return
        when (current) {
            is Desired.Create -> sendJson(buildJsonObject {
                put("type", "together_create")
                put("name", current.name)
            })
            is Desired.Join -> sendJson(buildJsonObject {
                put("type", "together_join")
                put("code", current.code)
                put("name", current.name)
            })
        }
    }

    private fun handleEvent(event: OuvirJuntosEvent) {
        when (event.type) {
            "together_created" -> {
                val code = event.code ?: event.room?.code ?: return
                desired = Desired.Join(code, desired?.name.orEmpty())
                _state.update {
                    it.copy(
                        phase = OuvirJuntosPhase.InRoom,
                        code = code,
                        isHost = true,
                        participants = event.room?.participants ?: it.participants,
                        reconnecting = false,
                        notice = null,
                    )
                }
                startHostBroadcast()
            }
            "together_joined" -> {
                val room = event.room ?: return
                desired = Desired.Join(room.code, desired?.name.orEmpty())
                val wasHost = _state.value.isHost
                _state.update {
                    it.copy(
                        phase = OuvirJuntosPhase.InRoom,
                        code = room.code,
                        participants = room.participants,
                        reconnecting = false,
                        notice = null,
                    )
                }
                if (wasHost) {
                    startHostBroadcast()
                } else {
                    // Entrada tardia: já entra na música e no ponto atuais.
                    event.state?.let { applyGuestState(it, event.serverTime) }
                }
            }
            "together_presence" -> {
                val participants = event.participants ?: return
                _state.update { it.copy(participants = participants) }
            }
            "together_state" -> {
                val trackState = event.state ?: return
                if (!_state.value.isHost && _state.value.phase == OuvirJuntosPhase.InRoom) {
                    applyGuestState(trackState, event.serverTime)
                }
            }
            "together_pong" -> {
                val clientTime = event.clientTime ?: return
                val serverTime = event.serverTime ?: return
                clock.onPong(clientTime, System.currentTimeMillis(), serverTime)
            }
            "together_closed" -> {
                finishWithNotice(
                    if (_state.value.isHost) OuvirJuntosNotice.RoomClosed else OuvirJuntosNotice.HostLeft,
                )
            }
            "together_error" -> handleError(event.error)
            else -> Unit // Mensagens do chat e outros tipos são ignorados aqui.
        }
    }

    private fun handleError(rawError: String?) {
        // Só códigos conhecidos viram mensagem específica; qualquer outro
        // texto do servidor vira erro genérico e nunca é exibido.
        when (rawError?.trim()) {
            "authentication_required", "unauthorized" -> finishToLogin()
            "room_not_found", "not_found" -> finishWithNotice(OuvirJuntosNotice.RoomNotFound)
            "invalid_code" -> finishWithNotice(OuvirJuntosNotice.InvalidCode)
            "room_full" -> finishWithNotice(OuvirJuntosNotice.RoomFull)
            "room_closed" -> finishWithNotice(OuvirJuntosNotice.RoomClosed)
            "not_in_room" -> finishWithNotice(OuvirJuntosNotice.RoomClosed)
            else -> {
                if (_state.value.phase == OuvirJuntosPhase.InRoom) {
                    _state.update { it.copy(notice = OuvirJuntosNotice.GenericError) }
                } else {
                    finishWithNotice(OuvirJuntosNotice.GenericError)
                }
            }
        }
    }

    private fun finishToLogin() {
        finished = true
        hostJob?.cancel()
        hostJob = null
        _state.value = OuvirJuntosUiState(phase = OuvirJuntosPhase.NeedsChatLogin)
    }

    private fun finishWithNotice(notice: OuvirJuntosNotice) {
        finished = true
        hostJob?.cancel()
        hostJob = null
        lastGuestTrackId = null
        _state.value = OuvirJuntosUiState(notice = notice)
        refreshLoginState()
    }

    // ------------------------------------------------------------------ host

    private fun startHostBroadcast() {
        if (hostJob?.isActive == true) return
        hostJob = scope.launch {
            var lastTrackId: String? = null
            var lastPlaying: Boolean? = null
            var lastSentAt = 0L
            var lastPositionMs = 0L
            var lastCheckAt = System.currentTimeMillis()
            while (isActive) {
                val connection = playerConnection
                val metadata = connection?.mediaMetadata?.value
                val now = System.currentTimeMillis()
                if (connection == null || metadata == null || metadata.id.isLocalMediaId()) {
                    // Sem música (ou arquivo local, que os outros não têm):
                    // nada para transmitir por enquanto.
                    lastCheckAt = now
                    delay(HOST_POLL_MS)
                    continue
                }
                val positionMs = connection.player.currentPosition.coerceAtLeast(0L)
                val playing = connection.isPlaying.value
                val expectedMs = lastPositionMs + if (lastPlaying == true) now - lastCheckAt else 0L
                val jumped = lastTrackId == metadata.id &&
                    (positionMs - expectedMs).absoluteValue > SEEK_JUMP_MS
                if (metadata.id != lastTrackId || playing != lastPlaying || jumped ||
                    now - lastSentAt >= HOST_HEARTBEAT_MS
                ) {
                    val durationMs = connection.player.duration
                        .takeIf { it > 0L }
                        ?: (metadata.duration.toLong() * 1000L).coerceAtLeast(0L)
                    val trackState = OuvirJuntosTrackState(
                        trackId = metadata.id,
                        title = metadata.title,
                        artist = metadata.artists.joinToString(", ") { it.name },
                        thumbnailUrl = metadata.thumbnailUrl,
                        durationMs = durationMs,
                        positionMs = positionMs,
                        isPlaying = playing,
                    )
                    _state.update { it.copy(nowPlaying = trackState) }
                    sendJson(buildJsonObject {
                        put("type", "together_state")
                        putJsonObject("state") {
                            put("trackId", trackState.trackId)
                            put("title", trackState.title)
                            put("artist", trackState.artist)
                            trackState.thumbnailUrl?.let { put("thumbnailUrl", it) }
                            put("durationMs", trackState.durationMs)
                            put("positionMs", trackState.positionMs)
                            put("isPlaying", trackState.isPlaying)
                        }
                    })
                    lastTrackId = metadata.id
                    lastPlaying = playing
                    lastSentAt = now
                }
                lastPositionMs = positionMs
                lastCheckAt = now
                delay(HOST_POLL_MS)
            }
        }
    }

    // -------------------------------------------------------------- convidado

    private fun applyGuestState(trackState: OuvirJuntosTrackState, serverTime: Long?) {
        _state.update { it.copy(nowPlaying = trackState) }
        val connection = playerConnection ?: return
        if (trackState.trackId.isBlank()) return

        // Corrige o relógio com o ping/pong e avança a posição até "agora"
        // no relógio do servidor, para entrar no ponto certo.
        val serverNow = System.currentTimeMillis() + clock.snapshot().estimatedOffsetMs
        var targetMs = trackState.positionMs +
            if (trackState.isPlaying && serverTime != null) {
                (serverNow - serverTime).coerceAtLeast(0L)
            } else {
                0L
            }
        if (trackState.durationMs > 0L) targetMs = targetMs.coerceAtMost(trackState.durationMs)
        targetMs = targetMs.coerceAtLeast(0L)

        val now = System.currentTimeMillis()
        val currentId = connection.mediaMetadata.value?.id
        if (currentId != trackState.trackId) {
            // Evita reiniciar a mesma faixa enquanto ela ainda está carregando.
            if (lastGuestTrackId == trackState.trackId && now - lastGuestStartAt < GUEST_RESTART_GUARD_MS) return
            lastGuestTrackId = trackState.trackId
            lastGuestStartAt = now
            val metadata = MediaMetadata(
                id = trackState.trackId,
                title = trackState.title,
                artists = trackState.artist.takeIf { it.isNotBlank() }
                    ?.let { listOf(MediaMetadata.Artist(id = null, name = it)) }
                    .orEmpty(),
                duration = (trackState.durationMs / 1000L).toInt(),
                thumbnailUrl = trackState.thumbnailUrl,
            )
            connection.playQueue(
                ListQueue(
                    title = trackState.title,
                    items = listOf(metadata.toMediaItem()),
                    startIndex = 0,
                    position = targetMs,
                ),
                playWhenReady = trackState.isPlaying,
            )
            return
        }

        val player = connection.player
        if (player.playWhenReady != trackState.isPlaying) {
            player.playWhenReady = trackState.isPlaying
        }
        val driftMs = (player.currentPosition - targetMs).absoluteValue
        val canSeek = player.playbackState == Player.STATE_READY ||
            player.playbackState == Player.STATE_ENDED
        if (driftMs > GUEST_DRIFT_MS && canSeek && now - lastGuestSeekAt > GUEST_SEEK_GUARD_MS) {
            player.seekTo(targetMs)
            lastGuestSeekAt = now
        }
    }

    private fun sendJson(payload: kotlinx.serialization.json.JsonObject) {
        val currentSocket = socket ?: return
        scope.launch {
            sendMutex.withLock {
                runCatching { currentSocket.send(Frame.Text(payload.toString())) }
            }
        }
    }

    private companion object {
        const val PING_INTERVAL_MS = 5_000L
        const val HOST_POLL_MS = 500L
        const val HOST_HEARTBEAT_MS = 2_000L
        const val SEEK_JUMP_MS = 2_000L
        const val GUEST_DRIFT_MS = 1_500L
        const val GUEST_SEEK_GUARD_MS = 3_000L
        const val GUEST_RESTART_GUARD_MS = 4_000L
    }
}
