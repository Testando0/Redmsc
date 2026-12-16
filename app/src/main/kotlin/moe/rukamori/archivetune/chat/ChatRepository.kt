/*
 * ArchiveTune (2026)
 * GPL-3.0 License | Contributors: see git history
 */
package moe.rukamori.archivetune.chat

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.content.TextContent
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.constants.ChatSessionTokenKey
import moe.rukamori.archivetune.constants.ChatSessionUserKey
import moe.rukamori.archivetune.constants.ChatAvatarKeyPrefix
import moe.rukamori.archivetune.utils.dataStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ChatUser(
    val id: String,
    val username: String,
    @SerialName("displayName") val displayName: String,
    val avatar: String? = null,
)

@Serializable
data class ChatMessage(
    val id: String,
    @SerialName("conversationId") val conversationId: String,
    val sender: ChatUser,
    val body: String,
    val track: JsonElement? = null,
    @SerialName("createdAt") val createdAt: String,
)

@Serializable
data class ChatMember(
    val id: String,
    val username: String,
    @SerialName("displayName") val displayName: String,
    val role: String = "member",
    val avatar: String? = null,
)

@Serializable
data class ChatConversation(
    val id: String,
    val kind: String,
    val title: String? = null,
    val members: List<ChatMember> = emptyList(),
    @SerialName("lastMessage") val lastMessage: ChatLastMessage? = null,
)

@Serializable
data class ChatLastMessage(
    val body: String = "",
    // ChatRM stores shared-track metadata as a JSON object. Keep this field
    // tolerant because older server responses may still return a string.
    val track: JsonElement? = null,
    @SerialName("senderUsername") val senderUsername: String? = null,
)

@Serializable
data class AuthResponse(val token: String, val user: ChatUser)
@Serializable
data class UserResponse(val user: ChatUser)
@Serializable
data class ConversationsResponse(val conversations: List<ChatConversation>)
@Serializable
data class ConversationResponse(val conversation: ChatConversation)
@Serializable
data class MessagesResponse(val messages: List<ChatMessage>)
@Serializable
data class MessageResponse(val message: ChatMessage)
@Serializable
data class AuthRequest(val username: String, val password: String, val displayName: String? = null, val avatar: String? = null)
@Serializable
data class NewConversationRequest(val kind: String = "private", val memberUsernames: List<String>)
@Serializable
data class NewMessageRequest(val body: String, val track: JsonElement? = null)

@Serializable
data class ChatTrack(
    val id: String,
    val title: String,
    val artists: List<String> = emptyList(),
    val duration: Int = -1,
    val thumbnailUrl: String? = null,
    val albumTitle: String? = null,
    val albumId: String? = null,
    val isMusicVideo: Boolean = false,
    val isPodcast: Boolean = false,
)

@Serializable
private data class ChatSocketEvent(val type: String, val message: ChatMessage? = null)

class ChatException(message: String) : Exception(message)

@Singleton
class ChatRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(this@ChatRepository.json) }
        install(WebSockets) { pingIntervalMillis = 25_000 }
        install(HttpTimeout) {
            // O servidor no Render (plano gratuito) hiberna e pode levar
            // dezenas de segundos para acordar. Com o timeout padrão de
            // ~10s o login sempre falhava na primeira tentativa com
            // "Socket timeout has expired".
            requestTimeoutMillis = 60_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 60_000
        }
    }
    private val baseUrl = BuildConfig.CHAT_SERVER_URL.trimEnd('/')
    private val tokenKey = ChatSessionTokenKey
    private val userKey = ChatSessionUserKey

    /** Restores the login after process/activity recreation. */
    suspend fun currentUser(): ChatUser? {
        val preferences = context.dataStore.data.first()
        val token = preferences[tokenKey]
        val encodedUser = preferences[userKey]
        if (token.isNullOrBlank() || encodedUser.isNullOrBlank()) return null
        return runCatching {
            val user = json.decodeFromString<ChatUser>(encodedUser)
            user.copy(avatar = preferences[avatarKey(user.username)] ?: user.avatar)
        }.getOrNull()
    }

    suspend fun register(username: String, password: String, displayName: String, avatar: String): ChatUser {
        val result = request<AuthResponse>("/v1/auth/register", json.encodeToString(AuthRequest(username, password, displayName, avatar)))
        saveSession(result)
        return result.user
    }

    suspend fun login(username: String, password: String): ChatUser {
        val result = request<AuthResponse>("/v1/auth/login", json.encodeToString(AuthRequest(username, password)))
        saveSession(result)
        return result.user
    }

    /** Token da sessão do chat, reaproveitado pelo "Ouvir juntos". */
    suspend fun sessionToken(): String? =
        context.dataStore.data.first()[tokenKey]?.takeIf { it.isNotBlank() }

    suspend fun logout() {
        context.dataStore.edit { it.remove(tokenKey); it.remove(userKey) }
    }

    suspend fun saveAvatar(avatar: String): ChatUser? {
        val preferences = context.dataStore.data.first()
        val encoded = preferences[userKey] ?: return null
        val current = runCatching { json.decodeFromString<ChatUser>(encoded) }.getOrNull() ?: return null
        val updated = current.copy(avatar = avatar)
        context.dataStore.edit {
            it[avatarKey(current.username)] = avatar
            it[userKey] = json.encodeToString(updated)
        }
        return updated
    }

    suspend fun conversations(): List<ChatConversation> = authorizedGet<ConversationsResponse>("/v1/conversations").conversations

    suspend fun createConversation(usernames: List<String>, title: String? = null): ChatConversation {
        val members = usernames.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().take(5)
        val group = members.size > 1
        val payload = buildJsonObject {
            put("kind", if (group) "group" else "private")
            if (group) put("title", title?.take(120) ?: "Música compartilhada")
            put("memberUsernames", json.encodeToJsonElement(members))
        }
        return authorizedPost<ConversationResponse>("/v1/conversations", payload.toString()).conversation
    }

    suspend fun createPrivateConversation(username: String): ChatConversation = createConversation(listOf(username))

    suspend fun messages(conversationId: String): List<ChatMessage> =
        authorizedGet<MessagesResponse>("/v1/conversations/$conversationId/messages").messages

    suspend fun sendMessage(conversationId: String, body: String): ChatMessage =
        authorizedPost<MessageResponse>("/v1/conversations/$conversationId/messages", json.encodeToString(NewMessageRequest(body))).message

    suspend fun sendTrack(conversationId: String, track: ChatTrack): ChatMessage =
        authorizedPost<MessageResponse>(
            "/v1/conversations/$conversationId/messages",
            json.encodeToString(NewMessageRequest(body = "🎵", track = json.encodeToJsonElement(track))),
        ).message

    suspend fun listenForMessages(onMessage: suspend (ChatMessage) -> Unit) {
        val token = context.dataStore.data.first()[tokenKey] ?: throw ChatException("authentication_required")
        val websocketUrl = baseUrl
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://") + "/v1/ws?token=${java.net.URLEncoder.encode(token, Charsets.UTF_8.name())}"
        client.webSocket(urlString = websocketUrl) {
            for (frame in incoming) {
                if (frame is Frame.Text) {
                    val event = runCatching { json.decodeFromString<ChatSocketEvent>(frame.readText()) }.getOrNull()
                    event?.message?.let { message -> onMessage(message) }
                }
            }
        }
    }

    private suspend fun saveSession(response: AuthResponse) {
        val savedAvatar = context.dataStore.data.first()[avatarKey(response.user.username)]
        val user = response.user.copy(avatar = savedAvatar ?: response.user.avatar)
        context.dataStore.edit {
            it[tokenKey] = response.token
            it[userKey] = json.encodeToString(user)
            user.avatar?.let { avatar -> it[avatarKey(user.username)] = avatar }
        }
    }

    private fun avatarKey(username: String) = stringPreferencesKey("$ChatAvatarKeyPrefix${username.lowercase()}")

    private suspend inline fun <reified T> authorizedGet(path: String): T = request(path, null, authorized = true)
    private suspend inline fun <reified T> authorizedPost(path: String, payload: String): T = request(path, payload, authorized = true)

    private suspend inline fun <reified T> request(path: String, payload: String?, authorized: Boolean = false): T {
        try {
            val response = if (payload == null) {
                client.get(baseUrl + path) { if (authorized) bearer() }
            } else {
                client.post(baseUrl + path) {
                    contentType(ContentType.Application.Json)
                    if (authorized) bearer()
                    setBody(TextContent(payload, ContentType.Application.Json))
                }
            }
            if (response.status != HttpStatusCode.OK && response.status != HttpStatusCode.Created) {
                val error = runCatching { json.decodeFromString<ApiError>(response.bodyAsText()).error }.getOrNull()
                // Erro 5xx = servidor fora do ar / acordando: mensagem própria.
                // Qualquer outro erro do servidor só vaza se for um código
                // conhecido; texto arbitrário do servidor nunca chega à UI.
                throw ChatException(
                    if (response.status.value >= 500) "server_unavailable" else safeServerError(error),
                )
            }
            return response.body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ChatException) {
            throw e
        } catch (_: IOException) {
            // Timeout, sem internet, Render hibernando, etc. A mensagem
            // original (ex.: "Socket timeout has expired [url=...]")
            // contém URL e detalhes técnicos e nunca pode ir para a UI.
            throw ChatException("server_unavailable")
        } catch (_: Exception) {
            throw ChatException("chat_request_failed")
        }
    }

    /**
     * Só aceita códigos de erro conhecidos do servidor. Qualquer outro
     * texto (HTML de proxy, stack trace, URL, etc.) vira erro genérico.
     */
    private fun safeServerError(raw: String?): String {
        val code = raw?.trim().orEmpty()
        return if (code in KNOWN_SERVER_ERRORS) code else "chat_request_failed"
    }

    companion object {
        private val KNOWN_SERVER_ERRORS = setOf(
            "username_taken",
            "invalid_credentials",
            "member_not_found",
            "private_chat_needs_one_member",
            "cannot_chat_with_self",
            "invalid_username",
            "invalid_password",
            "authentication_required",
            "chat_request_failed",
            "server_unavailable",
        )
    }

    private suspend fun io.ktor.client.request.HttpRequestBuilder.bearer() {
        context.dataStore.data.first()[tokenKey]?.let { header("Authorization", "Bearer $it") }
    }

    @Serializable private data class ApiError(val error: String = "chat_request_failed")
}
