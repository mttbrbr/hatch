package app.hatch.feature.servers

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import app.hatch.core.ui.Hatch
import app.hatch.core.ui.HatchFonts
import app.hatch.core.ui.HatchWordmark
import app.hatch.core.ui.Kicker
import app.hatch.core.ui.NeonTag
import app.hatch.core.ui.StatusDot
import app.hatch.core.ui.neonGlow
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.model.AuthMethod
import app.hatch.core.model.Server

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerListScreen(
    viewModel: ServerListViewModel,
    connectedIds: Set<Long>,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onConnect: (Server) -> Unit,
    onKeys: () -> Unit,
    onSettings: () -> Unit,
) {
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<Server?>(null) }
    var pendingForget by remember { mutableStateOf<Server?>(null) }
    var query by remember { mutableStateOf("") }
    val p = Hatch.palette

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HatchWordmark(Modifier.weight(1f), size = 30)
                IconButton(onClick = onKeys) { Icon(Icons.Outlined.Key, "Chiavi SSH", tint = p.textMuted) }
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Tune, "Impostazioni", tint = p.textMuted) }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                containerColor = p.accent,
                contentColor = Color.Black,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.neonGlow(p.glow(0.45f), 16.dp, 16.dp),
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("server", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) },
            )
        },
    ) { padding ->
        val list = servers
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() -> EmptyState(Modifier.padding(padding))
            else -> {
                val q = query.trim().lowercase()
                val shown = if (q.isEmpty()) list else list.filter {
                    q in it.displayName.lowercase() || q in it.address.lowercase()
                }
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 12.dp, end = 12.dp,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val live = list.count { it.id in connectedIds }
                    if (live > 0) item(key = "live") {
                        LivePill(live, Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp))
                    }
                    if (list.size >= 4) item(key = "search") {
                        SearchField(query, { query = it }, Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp))
                    }
                    items(shown, key = { it.id }) { server ->
                        ServerRow(
                            server = server,
                            live = server.id in connectedIds,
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
                TextButton(onClick = { viewModel.forgetHostKey(server); pendingForget = null }) { Text("Dimentica", color = Hatch.palette.danger) }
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
                TextButton(onClick = { viewModel.delete(server.id); pendingDelete = null }) { Text("Elimina", color = Hatch.palette.danger) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Annulla") } },
        )
    }
}

@Composable
private fun LivePill(count: Int, modifier: Modifier) {
    val p = Hatch.palette
    Row(
        modifier
            .border(1.dp, p.accentLine, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(p.accent, glowing = true, size = 7.dp)
        Text(
            if (count == 1) "1 sessione attiva" else "$count sessioni attive",
            Modifier.padding(start = 8.dp),
            color = p.accent,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    val p = Hatch.palette
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("cerca server", color = p.textFaint) },
        leadingIcon = { Icon(Icons.Filled.Search, null, tint = p.textFaint) },
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = p.hairline),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerRow(
    server: Server,
    live: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onForgetHostKey: () -> Unit,
    onForgetPassword: () -> Unit,
) {
    val p = Hatch.palette
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (live) p.accent.copy(alpha = 0.04f) else Color.Transparent)
            .border(1.dp, if (live) p.accentLine else Color.Transparent, shape)
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).border(1.dp, p.outline, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Dns, null, tint = if (live) p.accent else p.textFaint) }
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    server.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (live) StatusDot(p.accent, glowing = true, Modifier.padding(start = 8.dp), size = 7.dp)
            }
            Text(
                server.address,
                style = MaterialTheme.typography.labelMedium,
                color = p.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AuthTag(server.authMethod, Modifier.padding(start = 8.dp))
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Azioni", tint = p.textFaint) }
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
                    text = { Text("Elimina", color = p.danger) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = p.danger) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun AuthTag(method: AuthMethod, modifier: Modifier) {
    val p = Hatch.palette
    when (method) {
        AuthMethod.KEY -> NeonTag("KEY", p.accent, modifier)
        AuthMethod.PASSWORD -> NeonTag("PWD", p.textMuted, modifier, outline = p.outline)
        AuthMethod.NONE -> NeonTag("TS", p.secondary, modifier)
    }
}

@Composable
private fun EmptyState(modifier: Modifier) {
    val p = Hatch.palette
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Kicker("Nessun server")
        Spacer(Modifier.height(12.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = p.accent)) { append("$ ") }
                append("hatch add ")
                withStyle(SpanStyle(color = p.secondary)) { append("utente@host") }
            },
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = HatchFonts.mono, fontWeight = FontWeight.Medium),
            color = p.text,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Aggiungi il primo server con il pulsante in basso. Vanno bene anche gli indirizzi Tailscale (100.x.y.z o nome.ts.net).",
            style = MaterialTheme.typography.bodyMedium,
            color = p.textMuted,
        )
    }
}

fun AuthMethod.label(): String = when (this) {
    AuthMethod.PASSWORD -> "Password"
    AuthMethod.KEY -> "Chiave"
    AuthMethod.NONE -> "Tailscale SSH"
}

/** Fits a three-way segmented control. */
fun AuthMethod.shortLabel(): String = when (this) {
    AuthMethod.PASSWORD -> "Password"
    AuthMethod.KEY -> "Chiave"
    AuthMethod.NONE -> "Tailscale"
}
