package moe.rukamori.archivetune.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ChatUiState {
    data object Loading : ChatUiState
    data object SignedOut : ChatUiState
    data class Ready(val user: ChatUser) : ChatUiState
    data class Error(val message: String) : ChatUiState
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val repository: ChatRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<ChatUiState>(ChatUiState.Loading)
    val state: StateFlow<ChatUiState> = _state.asStateFlow()
    private val _conversations = MutableStateFlow<List<ChatConversation>>(emptyList())
    val conversations: StateFlow<List<ChatConversation>> = _conversations.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private var activeConversation: String? = null
    private var refreshJob: Job? = null

    fun load() {
        if (_state.value != ChatUiState.Loading) return
        viewModelScope.launch {
            _state.value = repository.currentUser()?.let { ChatUiState.Ready(it) } ?: ChatUiState.SignedOut
            if (_state.value is ChatUiState.Ready) refreshConversations()
        }
    }

    fun authenticate(username: String, password: String, displayName: String, avatarKey: String, register: Boolean) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                if (register) repository.register(username, password, displayName, avatarKey) else repository.login(username, password)
            }.onSuccess { user ->
                _state.value = ChatUiState.Ready(user)
                refreshConversations()
            }.onFailure { _state.value = ChatUiState.Error(errorText(it)) }
            _busy.value = false
        }
    }

    fun updateAvatar(avatarKey: String) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.updateAvatar(avatarKey) }
                .onSuccess { _state.value = ChatUiState.Ready(it); refreshConversations() }
                .onFailure { _state.value = ChatUiState.Error(errorText(it)) }
            _busy.value = false
        }
    }
    fun logout() {
        refreshJob?.cancel()
        viewModelScope.launch { repository.logout(); _conversations.value = emptyList(); _messages.value = emptyList(); _state.value = ChatUiState.SignedOut }
    }

    fun refreshConversations() {
        viewModelScope.launch {
            runCatching { repository.conversations() }
                .onSuccess { _conversations.value = it }
                // A temporary server/network failure must not turn a valid
                // persisted login into the authentication screen.
                .onFailure { if (_state.value !is ChatUiState.Ready) _state.value = ChatUiState.Error(errorText(it)) }
        }
    }

    fun selectConversation(conversation: ChatConversation) {
        activeConversation = conversation.id
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            refreshMessagesOnce(conversation.id)
            while (true) {
                runCatching {
                    repository.listenForMessages { message ->
                        if (message.conversationId == conversation.id && _messages.value.none { it.id == message.id }) {
                            _messages.value = _messages.value + message
                        }
                    }
                }.onFailure { error ->
                    if (error is ChatException) _state.value = ChatUiState.Error(errorText(error))
                    runCatching { repository.messages(conversation.id) }.onSuccess { _messages.value = it }
                }
                // Render can hibernate or briefly drop WebSocket connections. Reconnect without losing the chat.
                delay(1_000)
            }
        }
    }

    fun clearSelection() {
        activeConversation = null
        refreshJob?.cancel()
        _messages.value = emptyList()
    }

    fun createConversation(username: String) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.createPrivateConversation(username) }
                .onSuccess { conversation -> refreshConversations(); selectConversation(conversation) }
                .onFailure { _state.value = ChatUiState.Error(errorText(it)) }
            _busy.value = false
        }
    }

    fun send(body: String) {
        val conversationId = activeConversation ?: return
        viewModelScope.launch {
            if (body.isBlank()) return@launch
            runCatching { repository.sendMessage(conversationId, body.trim()) }
                .onSuccess { refreshMessagesOnce(conversationId); refreshConversations() }
                .onFailure { _state.value = ChatUiState.Error(errorText(it)) }
        }
    }

    fun shareTrack(track: ChatTrack, usernames: List<String>) {
        viewModelScope.launch {
            val recipients = usernames.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().take(5)
            if (recipients.isEmpty()) return@launch
            _busy.value = true
            runCatching {
                val conversation = repository.createConversation(recipients, track.title)
                repository.sendTrack(conversation.id, track)
            }.onSuccess {
                refreshConversations()
            }.onFailure { _state.value = ChatUiState.Error(errorText(it)) }
            _busy.value = false
        }
    }

    private fun refreshMessagesOnce(id: String) {
        viewModelScope.launch { runCatching { repository.messages(id) }.onSuccess { _messages.value = it } }
    }

    private fun errorText(error: Throwable): String = when ((error as? ChatException)?.message) {
        "username_taken" -> "Esse username já está em uso."
        "invalid_credentials" -> "Username ou senha inválidos."
        "member_not_found" -> "Usuário não encontrado."
        "private_chat_needs_one_member" -> "Informe um username válido."
        "cannot_chat_with_self" -> "Escolha outro usuário para iniciar a conversa."
        "invalid_username" -> "Use 3–40 caracteres: letras minúsculas, números, ponto, hífen ou underline."
        "invalid_password" -> "A senha precisa ter pelo menos 8 caracteres."
        else -> "Não foi possível conectar ao chat. Tente novamente em instantes."
    }
}
