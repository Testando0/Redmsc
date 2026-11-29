package moe.rukamori.archivetune.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.chat.ChatTrack

@Composable
fun ChatMusicShareDialog(
    track: ChatTrack,
    suggestions: List<String>,
    onDismiss: () -> Unit,
    onSend: (List<String>) -> Unit,
) {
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
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(track.artists.joinToString(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("Selecione até 5 pessoas", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' || c == '-' } },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = addUsername, enabled = username.isNotBlank() && selected.size < 5, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Adicionar pessoa") }
                if (selected.isNotEmpty()) Text("Selecionados: ${selected.joinToString()}", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                suggestions.filterNot { it in selected }.take(8).forEach { suggestion ->
                    TextButton(onClick = { if (selected.size < 5) selected = selected + suggestion }, enabled = selected.size < 5) { Text("+ @$suggestion") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSend(selected.toList()) }, enabled = selected.isNotEmpty()) { Text("Enviar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
