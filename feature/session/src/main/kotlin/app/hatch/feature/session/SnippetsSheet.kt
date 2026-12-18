package app.hatch.feature.session

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.data.SnippetRepository
import app.hatch.core.model.Snippet
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnippetsSheet(
    serverId: Long,
    repo: SnippetRepository,
    onSend: (Snippet) -> Unit,
    onDismiss: () -> Unit,
) {
    val snippets by remember(serverId) { repo.forServer(serverId) }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<Snippet?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Snippet", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { editing = Snippet(serverId = serverId, name = "", command = "") }) {
                    Icon(Icons.Filled.Add, "Nuovo snippet")
                }
            }
            if (snippets.isEmpty()) Text(
                "Nessuno snippet. Aggiungine uno con +.",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(snippets, key = { it.id }) { s ->
                    ListItem(
                        modifier = Modifier.combinedClickable(
                            onClick = { onSend(s); onDismiss() },
                            onLongClick = { editing = s },
                        ),
                        leadingContent = { Icon(Icons.Filled.PlayArrow, null) },
                        headlineContent = { Text(s.name + if (s.serverId == null) "  · tutti i server" else "") },
                        supportingContent = {
                            Text(s.command, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = { IconButton(onClick = { editing = s }) { Icon(Icons.Outlined.Edit, "Modifica") } },
                    )
                }
            }
        }
    }

    editing?.let { s -> SnippetEditor(s, serverId, repo, onClose = { editing = null }) }
}

@Composable
private fun SnippetEditor(initial: Snippet, serverId: Long, repo: SnippetRepository, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial.name) }
    var command by remember { mutableStateOf(initial.command) }
    var run by remember { mutableStateOf(initial.runImmediately) }
    var global by remember { mutableStateOf(initial.serverId == null) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (initial.id == 0L) "Nuovo snippet" else "Modifica snippet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("Nome") }, singleLine = true)
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it.take(4000) },
                    label = { Text("Comando") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    minLines = 2,
                )
                Text(
                    "Non inserire password negli snippet: sono salvati in chiaro.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(run, { run = it }); Text("Esegui subito (premi Invio)")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(global, { global = it }); Text("Disponibile su tutti i server")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && command.isNotBlank(),
                onClick = {
                    scope.launch {
                        repo.save(initial.copy(name = name, command = command, runImmediately = run, serverId = if (global) null else serverId))
                        onClose()
                    }
                },
            ) { Text("Salva") }
        },
        dismissButton = {
            Row {
                if (initial.id != 0L) TextButton(onClick = { scope.launch { repo.delete(initial.id); onClose() } }) {
                    Text("Elimina", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onClose) { Text("Annulla") }
            }
        },
    )
}
