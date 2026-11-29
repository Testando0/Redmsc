@file:OptIn(ExperimentalMaterial3Api::class)
package moe.rukamori.archivetune.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.chat.ChatConversation
import moe.rukamori.archivetune.chat.ChatMessage
import moe.rukamori.archivetune.chat.ChatTrack
import moe.rukamori.archivetune.chat.ChatUiState
import moe.rukamori.archivetune.chat.ChatViewModel
import moe.rukamori.archivetune.constants.MiniPlayerHeight
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.queues.ListQueue
import coil3.compose.AsyncImage

@Composable
fun ChatScreen(
    navController: NavController,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val playerConnection = LocalPlayerConnection.current
    val isPlaying by (playerConnection?.isPlaying ?: flowOf(false)).collectAsStateWithLifecycle(initialValue = false)
    val currentMetadata by (playerConnection?.mediaMetadata ?: flowOf<MediaMetadata?>(null)).collectAsStateWithLifecycle(initialValue = null)
    var selected by remember { mutableStateOf<ChatConversation?>(null) }
    var showNewChat by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.load() }

    when (val current = state) {
        ChatUiState.Loading -> LoadingChat()
        ChatUiState.SignedOut, is ChatUiState.Error -> AuthChat(viewModel, state, busy)
        is ChatUiState.Ready -> {
            if (selected == null) {
                ConversationList(
                    user = current.user.username,
                    conversations = conversations,
                    onBack = { navController.navigateUp() },
                    onLogout = viewModel::logout,
                    onNewChat = { showNewChat = true },
                    onOpen = { selected = it; viewModel.selectConversation(it) },
                )
            } else {
                ConversationDetail(
                    conversation = selected!!,
                    messages = messages,
                    currentUsername = current.user.username,
                    musicPlaying = isPlaying,
                    currentTrack = currentMetadata?.toChatTrack(),
                    availableRecipients = conversations.flatMap { conversation -> conversation.members.mapNotNull { member -> member.username.takeUnless { it == current.user.username } } }.distinct(),
                    onBack = { selected = null; viewModel.clearSelection() },
                    onSend = viewModel::send,
                    onShareTrack = viewModel::shareTrack,
                )
                BackHandler { selected = null; viewModel.clearSelection() }
            }
            if (showNewChat) {
                NewChatDialog(busy = busy, onDismiss = { showNewChat = false }) { username ->
                    showNewChat = false
                    viewModel.createConversation(username)
                }
            }
        }
    }
}

@Composable private fun LoadingChat() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun AuthChat(viewModel: ChatViewModel, state: ChatUiState, busy: Boolean) {
    var register by rememberSaveable { mutableStateOf(true) }
    var username by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val error = (state as? ChatUiState.Error)?.message
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center) {
        Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(18.dp))
        Text("Chat da comunidade", style = MaterialTheme.typography.headlineMedium)
        Text("Crie sua conta e converse em tempo real com a comunidade pelo username.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
        if (register) OutlinedTextField(displayName, { displayName = it }, label = { Text("Nome de exibição") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' || c == '-' } }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
        OutlinedTextField(password, { password = it }, label = { Text("Senha") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp))
        Button(onClick = { viewModel.authenticate(username, password, displayName.ifBlank { username }, register) }, enabled = !busy && username.length >= 3 && password.length >= 8 && (!register || displayName.isNotBlank()), modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (register) "Criar conta" else "Entrar")
        }
        TextButton(onClick = { register = !register }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(if (register) "Já tenho uma conta" else "Criar uma conta") }
    }
}

@Composable
private fun ConversationList(user: String, conversations: List<ChatConversation>, onBack: () -> Unit, onLogout: () -> Unit, onNewChat: () -> Unit, onOpen: (ChatConversation) -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("Chat") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Voltar") } }, actions = { IconButton(onClick = onNewChat) { Icon(Icons.Outlined.AddComment, "Nova conversa") }; IconButton(onClick = onLogout) { Icon(Icons.Outlined.Logout, "Sair") } }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text("@$user", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
            if (conversations.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary); Text("Nenhuma conversa ainda", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)); Text("Toque em + para conversar com alguém pelo username.", textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, start = 28.dp, end = 28.dp)) } }
            else LazyColumn { items(conversations, key = { it.id }) { conversation ->
                val other = conversation.members.firstOrNull { it.username != user }
                Row(Modifier.fillMaxWidth().clickable { onOpen(conversation) }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { Text((other?.displayName ?: other?.username ?: "?").take(1).uppercase()) }
                    Column(Modifier.padding(start = 14.dp).weight(1f)) { Text(other?.displayName ?: other?.username ?: "Conversa", style = MaterialTheme.typography.titleMedium); Text(conversation.lastMessage?.body ?: "Comece a conversa", maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            } }
        }
    }
}

@Composable
private fun ConversationDetail(conversation: ChatConversation, messages: List<ChatMessage>, currentUsername: String, musicPlaying: Boolean, currentTrack: ChatTrack?, availableRecipients: List<String>, onBack: () -> Unit, onSend: (String) -> Unit, onShareTrack: (ChatTrack, List<String>) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    var showShareMusic by rememberSaveable { mutableStateOf(false) }
    val playerConnection = LocalPlayerConnection.current
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex) }
    val other = conversation.members.firstOrNull { it.username != currentUsername }
    Scaffold(topBar = { TopAppBar(title = { Column { Text(other?.displayName ?: "Chat"); Text("@${other?.username ?: ""}", style = MaterialTheme.typography.labelSmall) } }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Voltar") } }) }, bottomBar = {
        Row(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 10.dp)
                .padding(bottom = if (musicPlaying) MiniPlayerHeight + 38.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(draft, { draft = it }, placeholder = { Text("Digite uma mensagem…") }, modifier = Modifier.weight(1f), maxLines = 4)
            IconButton(onClick = { showShareMusic = true }, enabled = currentTrack != null, modifier = Modifier.padding(start = 2.dp)) { Icon(Icons.Outlined.MusicNote, "Enviar música no chat") }
            FilledIconButton(onClick = { onSend(draft); draft = "" }, enabled = draft.isNotBlank(), modifier = Modifier.padding(start = 8.dp)) { Icon(Icons.Outlined.Send, "Enviar mensagem") }
        }
    }) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp)) {
            items(messages, key = { it.id }) { message ->
                val mine = message.sender.username == currentUsername
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    val track = message.track?.let { runCatching { chatJson.decodeFromJsonElement<ChatTrack>(it) }.getOrNull() }
                    if (track != null) MusicMessageCard(track, onClick = { playerConnection?.playQueue(ListQueue(track.title, listOf(track.toMediaMetadata().toMediaItem()))) })
                    else Text(message.body, color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 11.dp))
                }
            }
        }
    }
    if (showShareMusic) {
        MusicShareDialog(
            track = currentTrack,
            suggestions = availableRecipients,
            onDismiss = { showShareMusic = false },
            onSend = { recipients -> showShareMusic = false; currentTrack?.let { onShareTrack(it, recipients) } },
        )
    }
}

private val chatJson = Json { ignoreUnknownKeys = true }

private fun MediaMetadata.toChatTrack() = ChatTrack(
    id = id,
    title = title,
    artists = artists.map { it.name },
    duration = duration,
    thumbnailUrl = thumbnailUrl,
    albumTitle = album?.title,
    albumId = album?.id,
    isMusicVideo = isMusicVideo,
    isPodcast = isPodcast,
)

private fun ChatTrack.toMediaMetadata() = MediaMetadata(
    id = id,
    title = title,
    artists = artists.map { MediaMetadata.Artist(id = null, name = it) },
    duration = duration,
    thumbnailUrl = thumbnailUrl,
    album = albumId?.let { MediaMetadata.Album(it, albumTitle.orEmpty()) },
    isMusicVideo = isMusicVideo,
    isPodcast = isPodcast,
)

@Composable
private fun MusicMessageCard(track: ChatTrack, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClick = onClick)
            .padding(10.dp)
            .widthIn(max = 330.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text("Música compartilhada", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(track.artists.joinToString(), style = MaterialTheme.typography.bodySmall, maxLines = 1, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text("Toque para reproduzir", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 3.dp))
        }
        Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun MusicShareDialog(track: ChatTrack?, suggestions: List<String>, onDismiss: () -> Unit, onSend: (List<String>) -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val addUsername = {
        val value = username.trim().lowercase()
        if (value.isNotBlank() && selected.size < 5) {
            selected = selected + value
            username = ""
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enviar música no chat") },
        text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                if (track != null) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(track.artists.joinToString(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Text("Selecione até 5 pessoas", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' || c == '-' } },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = addUsername, enabled = username.isNotBlank() && selected.size < 5, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Adicionar pessoa") }
                if (selected.isNotEmpty()) {
                    Text("Selecionados: ${selected.joinToString()}", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                }
                suggestions.filterNot { it in selected }.take(8).forEach { suggestion ->
                    TextButton(onClick = { if (selected.size < 5) selected = selected + suggestion }, enabled = selected.size < 5) { Text("+ @$suggestion") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSend(selected.toList()) }, enabled = selected.isNotEmpty() && track != null) { Text("Enviar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun NewChatDialog(busy: Boolean, onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Nova conversa") }, text = { OutlinedTextField(username, { username = it.lowercase() }, label = { Text("Username do usuário") }, singleLine = true) }, confirmButton = { TextButton(onClick = { onCreate(username.trim()) }, enabled = username.isNotBlank() && !busy) { Text("Iniciar") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}
