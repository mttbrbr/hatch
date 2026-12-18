package app.hatch.feature.servers

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.model.AuthMethod
import app.hatch.core.model.Server

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerListScreen(
    viewModel: ServerListViewModel,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onConnect: (Server) -> Unit,
    onKeys: () -> Unit,
) {
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<Server?>(null) }
    var pendingForget by remember { mutableStateOf<Server?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Hatch") },
                actions = { IconButton(onClick = onKeys) { Icon(Icons.Outlined.Key, "Chiavi SSH") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Server") },
            )
        },
    ) { padding ->
        val list = servers
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() -> EmptyState(Modifier.padding(padding))
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 88.dp,
                ),
            ) {
                items(list, key = { it.id }) { server ->
                    ServerRow(
                        server = server,
                        onClick = { onConnect(server) },
                        onEdit = { onEdit(server.id) },
                        onDelete = { pendingDelete = server },
                        onForgetHostKey = { pendingForget = server },
                        onForgetPassword = { viewModel.forgetPassword(server) },
                    )
                }
            }
        }
    }

    pendingForget?.let { server ->
        AlertDialog(
            onDismissRequest = { pendingForget = null },
            title = { Text("Dimenticare la host key?") },
            text = {
                Text(
                    "Hatch dimenticherà la chiave salvata per ${server.host}:${server.port}. " +
                        "Alla prossima connessione dovrai verificare di nuovo l'impronta. " +
                        "Fallo solo se sai perché la chiave del server è cambiata."
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.forgetHostKey(server); pendingForget = null }) { Text("Dimentica") }
            },
            dismissButton = { TextButton(onClick = { pendingForget = null }) { Text("Annulla") } },
        )
    }

    pendingDelete?.let { server ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Eliminare ${server.displayName}?") },
            text = { Text("Il server verrà rimosso dall'elenco.") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(server.id); pendingDelete = null }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Annulla") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerRow(
    server: Server,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onForgetHostKey: () -> Unit,
    onForgetPassword: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = { menu = true }),
        leadingContent = { Icon(Icons.Filled.Dns, contentDescription = null) },
        headlineContent = { Text(server.displayName) },
        supportingContent = {
            Text(
                text = server.address + "  ·  " + server.authMethod.label(),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Azioni") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Modifica") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                        onClick = { menu = false; onEdit() },
                    )
                    DropdownMenuItem(
                        text = { Text("Dimentica host key") },
                        leadingIcon = { Icon(Icons.Outlined.Key, null) },
                        onClick = { menu = false; onForgetHostKey() },
                    )
                    if (server.authMethod == AuthMethod.PASSWORD) DropdownMenuItem(
                        text = { Text("Dimentica password salvata") },
                        leadingIcon = { Icon(Icons.Outlined.Password, null) },
                        onClick = { menu = false; onForgetPassword() },
                    )
                    DropdownMenuItem(
                        text = { Text("Elimina") },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        },
    )
}

@Composable
private fun EmptyState(modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Dns, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Nessun server", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Aggiungi il primo server: anche un indirizzo Tailscale (100.x.y.z o nome.ts.net) va bene.",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

fun AuthMethod.label(): String = when (this) {
    AuthMethod.PASSWORD -> "Password"
    AuthMethod.KEY -> "Chiave"
    AuthMethod.NONE -> "Tailscale SSH"
}
