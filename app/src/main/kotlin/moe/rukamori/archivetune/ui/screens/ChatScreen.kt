@file:OptIn(ExperimentalMaterial3Api::class)
package moe.rukamori.archivetune.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.chat.ChatAvatarOptions
import moe.rukamori.archivetune.chat.ChatConversation
import moe.rukamori.archivetune.chat.ChatMessage
import moe.rukamori.archivetune.chat.ChatTrack
import moe.rukamori.archivetune.chat.ChatUiState
import moe.rukamori.archivetune.chat.ChatUser
import moe.rukamori.archivetune.chat.ChatViewModel
import moe.rukamori.archivetune.chat.chatAvatar
import moe.rukamori.archivetune.chat.toMediaMetadata
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.queues.ListQueue

@Composable
fun ChatScreen(navController: NavController, viewModel: ChatViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<ChatConversation?>(null) }
    var showNewChat by rememberSaveable { mutableStateOf(false) }
    var showAvatarEditor by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.load() }
    when (val current = state) {
        ChatUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        ChatUiState.SignedOut, is ChatUiState.Error -> AuthChat(viewModel, state, busy)
        is ChatUiState.Ready -> {
            if (selected == null) ConversationList(current.user, conversations, { navController.navigateUp() }, viewModel::logout, { showNewChat = true }, { showAvatarEditor = true }) { selected = it; viewModel.selectConversation(it) }
            else {
                ConversationDetail(selected!!, messages, current.user.username, { selected = null; viewModel.clearSelection() }, viewModel::send)
                BackHandler { selected = null; viewModel.clearSelection() }
            }
            if (showNewChat) NewChatDialog(busy, { showNewChat = false }) { showNewChat = false; viewModel.createConversation(it) }
            if (showAvatarEditor) AvatarDialog(current.user.avatarKey, { showAvatarEditor = false }) { showAvatarEditor = false; viewModel.updateAvatar(it) }
        }
    }
}

@Composable private fun ProfileAvatar(avatarKey: String?, modifier: Modifier = Modifier, size: Dp = 48.dp, contentDescription: String? = null) {
    val option = chatAvatar(avatarKey)
    Image(painterResource(option.resourceId), contentDescription, modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
}

@Composable private fun AvatarPicker(selected: String, onSelected: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChatAvatarOptions.forEach { option ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onSelected(option.key) }) {
                Box(Modifier.size(62.dp).clip(CircleShape).background(if (selected == option.key) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)) { ProfileAvatar(option.key, Modifier.align(Alignment.Center), 54.dp, option.label) }
                Text(option.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable private fun AuthChat(viewModel: ChatViewModel, state: ChatUiState, busy: Boolean) {
    var register by rememberSaveable { mutableStateOf(true) }
    var username by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var avatarKey by rememberSaveable { mutableStateOf(ChatAvatarOptions.first().key) }
    val error = (state as? ChatUiState.Error)?.message
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.Center) {
        Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(18.dp)); Text("Chat da comunidade", style = MaterialTheme.typography.headlineMedium)
        Text("Crie sua conta e converse em tempo real com a comunidade pelo username.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
        if (register) {
            Text("Escolha seu avatar", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
            AvatarPicker(avatarKey) { avatarKey = it }
            OutlinedTextField(displayName, { displayName = it }, label = { Text("Nome de exibição") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 14.dp))
        }
        OutlinedTextField(username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' || c == '-' } }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
        OutlinedTextField(password, { password = it }, label = { Text("Senha") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp))
        Button(onClick = { viewModel.authenticate(username, password, displayName.ifBlank { username }, avatarKey, register) }, enabled = !busy && username.length >= 3 && password.length >= 8 && (!register || displayName.isNotBlank()), modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (register) "Criar conta" else "Entrar") }
        TextButton(onClick = { register = !register }) { Text(if (register) "Já tenho uma conta" else "Criar uma conta") }
    }
}

@Composable private fun ConversationList(user: ChatUser, conversations: List<ChatConversation>, onBack: () -> Unit, onLogout: () -> Unit, onNewChat: () -> Unit, onEditAvatar: () -> Unit, onOpen: (ChatConversation) -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("Chat") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Voltar") } }, actions = { IconButton(onClick = onNewChat) { Icon(Icons.Outlined.AddComment, "Nova conversa") }; IconButton(onClick = onLogout) { Icon(Icons.Outlined.Logout, "Sair") } }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box { ProfileAvatar(user.avatarKey, size = 58.dp, contentDescription = "Avatar de ${user.displayName}"); IconButton(onClick = onEditAvatar, modifier = Modifier.align(Alignment.BottomEnd).size(28.dp)) { Icon(Icons.Outlined.Edit, "Editar avatar", tint = MaterialTheme.colorScheme.primary) } }
                Column(Modifier.padding(start = 14.dp)) { Text(user.displayName, style = MaterialTheme.typography.titleMedium); Text("@${user.username}", color = MaterialTheme.colorScheme.primary) }
            }
            if (conversations.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary); Text("Nenhuma conversa ainda", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)); Text("Toque em + para conversar com alguém pelo username.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, start = 28.dp, end = 28.dp)) } }
            else LazyColumn { items(conversations, key = { it.id }) { conversation ->
                val other = conversation.members.firstOrNull { it.username != user.username }
                Row(Modifier.fillMaxWidth().clickable { onOpen(conversation) }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProfileAvatar(other?.avatarKey, size = 52.dp, contentDescription = "Avatar de ${other?.displayName ?: "usuário"}")
                    Column(Modifier.padding(start = 14.dp).weight(1f)) { Text(other?.displayName ?: other?.username ?: "Conversa", style = MaterialTheme.typography.titleMedium); Text("@${other?.username ?: ""}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary); Text(conversation.lastMessage?.body ?: "Comece a conversa", maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            } }
        }
    }
}

@Composable private fun ConversationDetail(conversation: ChatConversation, messages: List<ChatMessage>, currentUsername: String, onBack: () -> Unit, onSend: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val playerConnection = LocalPlayerConnection.current; val listState = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex) }
    val other = conversation.members.firstOrNull { it.username != currentUsername }
    Scaffold(topBar = { TopAppBar(title = { Row(verticalAlignment = Alignment.CenterVertically) { ProfileAvatar(other?.avatarKey, size = 40.dp, contentDescription = "Avatar de ${other?.displayName ?: "usuário"}"); Column(Modifier.padding(start = 10.dp)) { Text(other?.displayName ?: "Chat"); Text("@${other?.username ?: ""}", style = MaterialTheme.typography.labelSmall) } } }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Voltar") } }) }, bottomBar = { Box(Modifier.fillMaxWidth().windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).union(androidx.compose.foundation.layout.WindowInsets.ime)).padding(bottom = 10.dp)) { Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(draft, { draft = it }, placeholder = { Text("Digite uma mensagem…") }, modifier = Modifier.weight(1f), maxLines = 4); FilledIconButton(onClick = { onSend(draft); draft = "" }, enabled = draft.isNotBlank(), modifier = Modifier.padding(start = 8.dp)) { Icon(Icons.Outlined.Send, "Enviar mensagem") } } } }) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 14.dp)) { items(messages, key = { it.id }) { message ->
            val mine = message.sender.username == currentUsername; val track = message.track?.let { runCatching { chatJson.decodeFromJsonElement<ChatTrack>(it) }.getOrNull() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) { if (track != null) MusicMessageCard(track) { playerConnection?.playQueue(ListQueue(track.title, listOf(track.toMediaMetadata().toMediaItem()))) } else Text(message.body, color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 11.dp)) }
        } }
    }
}

@Composable private fun AvatarDialog(selected: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) { var value by rememberSaveable(selected) { mutableStateOf(selected) }; AlertDialog(onDismissRequest = onDismiss, title = { Text("Alterar avatar") }, text = { AvatarPicker(value) { value = it } }, confirmButton = { TextButton(onClick = { onSelect(value) }) { Text("Salvar") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }) }
private val chatJson = Json { ignoreUnknownKeys = true }
@Composable private fun MusicMessageCard(track: ChatTrack, onClick: () -> Unit) { Row(Modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.secondaryContainer).clickable(onClick = onClick).padding(10.dp).widthIn(max = 330.dp), verticalAlignment = Alignment.CenterVertically) { AsyncImage(model = track.thumbnailUrl, contentDescription = null, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))); Column(Modifier.padding(start = 12.dp).weight(1f)) { Text("Música compartilhada", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary); Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1); Text(track.artists.joinToString(), style = MaterialTheme.typography.bodySmall, maxLines = 1, color = MaterialTheme.colorScheme.onSecondaryContainer); Text("Toque para reproduzir", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 3.dp)) }; Icon(Icons.Outlined.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 6.dp)) } }
@Composable private fun NewChatDialog(busy: Boolean, onDismiss: () -> Unit, onCreate: (String) -> Unit) { var username by rememberSaveable { mutableStateOf("") }; AlertDialog(onDismissRequest = onDismiss, title = { Text("Nova conversa") }, text = { OutlinedTextField(username, { username = it.lowercase() }, label = { Text("Username do usuário") }, singleLine = true) }, confirmButton = { TextButton(onClick = { onCreate(username.trim()) }, enabled = username.isNotBlank() && !busy) { Text("Iniciar") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }) }
