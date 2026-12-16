@file:OptIn(ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.together.OuvirJuntosNotice
import moe.rukamori.archivetune.together.OuvirJuntosPhase
import moe.rukamori.archivetune.together.OuvirJuntosUiState
import moe.rukamori.archivetune.together.OuvirJuntosViewModel

@Composable
fun OuvirJuntosScreen(
    navController: NavController,
    viewModel: OuvirJuntosViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playerConnection = LocalPlayerConnection.current

    LaunchedEffect(playerConnection) { viewModel.attachPlayer(playerConnection) }
    LaunchedEffect(Unit) { viewModel.refreshLoginState() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ouvir_juntos_title)) },
                navigationIcon = {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(Icons.Outlined.ArrowBack, stringResource(R.string.ouvir_juntos_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            when (state.phase) {
                OuvirJuntosPhase.NeedsChatLogin -> NeedsChatLogin(
                    onGoChat = { navController.navigate("chat") },
                )
                OuvirJuntosPhase.Connecting -> Connecting(onCancel = viewModel::leave)
                OuvirJuntosPhase.InRoom -> InRoom(state, onLeave = viewModel::leave)
                OuvirJuntosPhase.Idle -> Idle(
                    onCreate = viewModel::createRoom,
                    onJoin = viewModel::joinRoom,
                )
            }
            state.notice?.let { notice ->
                if (state.phase != OuvirJuntosPhase.InRoom || notice == OuvirJuntosNotice.GenericError) {
                    Text(
                        text = stringResource(notice.messageRes()),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
        }
    }
}

private fun OuvirJuntosNotice.messageRes(): Int = when (this) {
    OuvirJuntosNotice.GenericError -> R.string.ouvir_juntos_error_generic
    OuvirJuntosNotice.ConnectionFailed -> R.string.ouvir_juntos_error_connection
    OuvirJuntosNotice.RoomNotFound -> R.string.ouvir_juntos_error_room_not_found
    OuvirJuntosNotice.InvalidCode -> R.string.ouvir_juntos_error_invalid_code
    OuvirJuntosNotice.RoomFull -> R.string.ouvir_juntos_error_room_full
    OuvirJuntosNotice.HostLeft -> R.string.ouvir_juntos_error_host_left
    OuvirJuntosNotice.RoomClosed -> R.string.ouvir_juntos_error_room_closed
}

@Composable
private fun NeedsChatLogin(onGoChat: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.MusicNote,
            null,
            Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.ouvir_juntos_needs_chat),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Button(onClick = onGoChat, modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
            Text(stringResource(R.string.ouvir_juntos_go_chat))
        }
    }
}

@Composable
private fun Connecting(onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(Modifier.size(48.dp))
        Text(
            stringResource(R.string.ouvir_juntos_preparing),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            stringResource(R.string.ouvir_juntos_preparing_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        TextButton(onClick = onCancel, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.ouvir_juntos_cancel))
        }
    }
}

@Composable
private fun Idle(
    onCreate: () -> Unit,
    onJoin: (String) -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    Icon(
        Icons.Outlined.MusicNote,
        null,
        Modifier.size(56.dp),
        tint = MaterialTheme.colorScheme.primary,
    )
    Text(
        stringResource(R.string.ouvir_juntos_description),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp),
    )
    Button(onClick = onCreate, modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Text(stringResource(R.string.ouvir_juntos_create_room))
    }
    Text(
        stringResource(R.string.ouvir_juntos_or),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
    )
    OutlinedTextField(
        value = code,
        onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
        label = { Text(stringResource(R.string.ouvir_juntos_code_label)) },
        placeholder = { Text(stringResource(R.string.ouvir_juntos_code_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(
        onClick = { onJoin(code) },
        enabled = code.length == 6,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Text(stringResource(R.string.ouvir_juntos_join_room))
    }
}

@Composable
private fun InRoom(state: OuvirJuntosUiState, onLeave: () -> Unit) {
    val context = LocalContext.current
    var copied by rememberSaveable { mutableStateOf(false) }
    val code = state.code.orEmpty()
    val shareMessage = stringResource(R.string.ouvir_juntos_share_message, code)

    if (state.reconnecting) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
                stringResource(R.string.ouvir_juntos_reconnecting),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        Spacer(Modifier.size(16.dp))
    }

    Text(
        stringResource(R.string.ouvir_juntos_room_code),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        code,
        fontSize = 48.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 8.sp,
        modifier = Modifier.padding(vertical = 4.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("codigo", code))
            copied = true
        }) {
            Icon(painterResource(R.drawable.copy), null, Modifier.size(18.dp))
            Text(
                stringResource(
                    if (copied) R.string.ouvir_juntos_code_copied else R.string.ouvir_juntos_copy_code,
                ),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        OutlinedButton(onClick = {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareMessage)
            }
            context.startActivity(Intent.createChooser(intent, null))
        }) {
            Icon(painterResource(R.drawable.share), null, Modifier.size(18.dp))
            Text(
                stringResource(R.string.ouvir_juntos_share_code),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }

    Spacer(Modifier.size(24.dp))
    Text(
        stringResource(
            if (state.isHost) R.string.ouvir_juntos_host_hint else R.string.ouvir_juntos_guest_hint,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(Modifier.size(20.dp))
    Text(
        stringResource(R.string.ouvir_juntos_now_playing),
        style = MaterialTheme.typography.titleMedium,
    )
    val nowPlaying = state.nowPlaying
    if (nowPlaying == null || nowPlaying.trackId.isBlank()) {
        Text(
            stringResource(
                if (state.isHost) {
                    R.string.ouvir_juntos_waiting_music_host
                } else {
                    R.string.ouvir_juntos_waiting_music_guest
                },
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    } else {
        Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Row(
                Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.MusicNote, null, Modifier.size(28.dp))
                    if (!nowPlaying.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = nowPlaying.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                        )
                    }
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text(
                        nowPlaying.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (nowPlaying.artist.isNotBlank()) {
                        Text(
                            nowPlaying.artist,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.size(24.dp))
    Text(
        stringResource(R.string.ouvir_juntos_participants),
        style = MaterialTheme.typography.titleMedium,
    )
    state.participants.forEach { participant ->
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Person, null, Modifier.size(24.dp))
            Text(
                participant.name.ifBlank { stringResource(R.string.ouvir_juntos_someone) },
                modifier = Modifier.padding(start = 12.dp).weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (participant.isHost) {
                Text(
                    stringResource(R.string.ouvir_juntos_host_badge),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }

    Button(
        onClick = onLeave,
        modifier = Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 16.dp),
    ) {
        Text(stringResource(R.string.ouvir_juntos_leave_room))
    }
}
