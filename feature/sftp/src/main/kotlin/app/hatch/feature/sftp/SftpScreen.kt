package app.hatch.feature.sftp

import android.net.Uri
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import android.os.SystemClock
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import app.hatch.core.transport.RemoteEntry
import app.hatch.core.ui.Hatch
import app.hatch.core.ui.HatchFonts
import app.hatch.core.ui.NeonProgress
import app.hatch.core.ui.neonGlow
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.transport.RemotePaths
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SftpScreen(viewModel: SftpViewModel, title: String, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    var selected by remember { mutableStateOf<RemoteEntry?>(null) }
    var newFolder by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<RemoteEntry?>(null) }
    var deleting by remember { mutableStateOf<RemoteEntry?>(null) }
    var downloadTarget by remember { mutableStateOf<RemoteEntry?>(null) }
    var overwrite by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val e = downloadTarget
        if (uri != null && e != null) viewModel.download(e, uri, context.contentResolver)
        downloadTarget = null
    }
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.upload(uri, context.contentResolver) { name -> overwrite = uri to name }
    }

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() }
    }

    state.editor?.let { ed ->
        EditorScreen(viewModel, ed, state.conflict)
        return
    }

    BackHandler(enabled = state.path != "/" && state.path.isNotEmpty()) { viewModel.up() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title)
                        Text(state.path, style = MaterialTheme.typography.labelSmall, color = Hatch.palette.secondary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = {
                    IconButton(onClick = viewModel::up) { Icon(Icons.Filled.ArrowUpward, "Cartella superiore") }
                    IconButton(onClick = viewModel::refresh) { Icon(Icons.Filled.Refresh, "Aggiorna") }
                    IconButton(onClick = { newFolder = true }) { Icon(Icons.Filled.CreateNewFolder, "Nuova cartella") }
                },
            )
        },
        floatingActionButton = {
            if (!state.disconnected) FloatingActionButton(
                onClick = { openDoc.launch(arrayOf("*/*")) },
                containerColor = Hatch.palette.accent,
                contentColor = Color.Black,
                modifier = Modifier.neonGlow(Hatch.palette.glow(0.45f), 16.dp, 16.dp),
            ) {
                Icon(Icons.Filled.Upload, "Carica file")
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.transfer?.let { t -> TransferCard(t, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            if (state.disconnected) {
                Text("Sessione non connessa: torna al terminale e riconnettiti.", Modifier.padding(16.dp))
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                items(state.entries, key = { it.path }) { e ->
                    ListItem(
                        modifier = Modifier.clickable { if (e.isDirectory) viewModel.navigate(e.path) else selected = e },
                        leadingContent = {
                            Icon(
                                when {
                                    e.isSymlink -> Icons.Filled.Link
                                    e.isDirectory -> Icons.Filled.Folder
                                    else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                },
                                null,
                                tint = entryColor(e),
                            )
                        },
                        headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = entryColor(e, name = true)) },
                        supportingContent = {
                            Text(
                                "${e.permissions}  " + (if (e.isDirectory) "" else Formatter.formatShortFileSize(context, e.size) + "  ") +
                                    DateFormat.getDateFormat(context).format(Date(e.mtime * 1000)),
                                fontFamily = HatchFonts.mono, fontSize = 11.sp, color = Hatch.palette.textFaint,
                            )
                        },
                        trailingContent = {
                            if (e.isDirectory) TextButton(onClick = { selected = e }) { Text("…") }
                        },
                    )
                }
            }
        }
    }

    selected?.let { e ->
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(Modifier.padding(bottom = 32.dp)) {
                Text(e.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
                if (!e.isDirectory) {
                    SheetAction("Modifica come testo", enabled = e.size <= SftpViewModel.MAX_EDIT_BYTES) {
                        selected = null; viewModel.openEditor(e)
                    }
                    SheetAction("Scarica sul telefono") {
                        selected = null; downloadTarget = e; createDoc.launch(RemotePaths.localName(e.name))
                    }
                }
                SheetAction("Rinomina") { selected = null; renaming = e }
                SheetAction(if (e.isDirectory) "Elimina (solo se vuota)" else "Elimina") { selected = null; deleting = e }
            }
        }
    }

    if (newFolder) NameDialog("Nuova cartella", "", onDismiss = { newFolder = false }) { viewModel.mkdir(it); newFolder = false }
    renaming?.let { e -> NameDialog("Rinomina", e.name, onDismiss = { renaming = null }) { viewModel.rename(e, it); renaming = null } }
    deleting?.let { e ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Eliminare ${e.name}?") },
            text = { Text("L'operazione sul server non è reversibile.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(e); deleting = null }) { Text("Elimina", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annulla") } },
        )
    }
    overwrite?.let { (uri, name) ->
        AlertDialog(
            onDismissRequest = { overwrite = null },
            title = { Text("Sovrascrivere $name?") },
            text = { Text("Esiste già un file con questo nome nella cartella.") },
            confirmButton = {
                TextButton(onClick = { viewModel.upload(uri, context.contentResolver, overwrite = true) {}; overwrite = null }) {
                    Text("Sovrascrivi", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { overwrite = null }) { Text("Annulla") } },
        )
    }
}

/** Like `ls --color`: directories in the secondary neon, executables in the accent. */
@Composable
private fun entryColor(e: RemoteEntry, name: Boolean = false): Color {
    val p = Hatch.palette
    return when {
        e.isDirectory -> p.secondary
        e.permissions.contains('x') -> p.accent
        name -> p.text
        else -> p.textFaint
    }
}

@Composable
private fun TransferCard(t: SftpViewModel.Transfer, modifier: Modifier) {
    val p = Hatch.palette
    val context = LocalContext.current
    val size = { n: Long -> Formatter.formatShortFileSize(context, n) }
    val speed = t.bytesPerSecond(SystemClock.elapsedRealtime())
    Column(
        modifier
            .fillMaxWidth()
            .border(1.dp, p.accentLine, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row {
            Text(
                (if (t.upload) "↑ " else "↓ ") + t.label,
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = p.text,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            t.fraction?.let { Text("${(it * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = p.accent) }
        }
        NeonProgress(t.fraction)
        Text(
            size(t.done) + (if (t.total > 0) " di " + size(t.total) else "") +
                (if (speed > 0) " · " + size(speed) + "/s" else ""),
            style = MaterialTheme.typography.labelSmall,
            color = p.textFaint,
        )
    }
}

@Composable
private fun SheetAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    ListItem(
        headlineContent = {
            Text(label, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
        },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    )
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val valid = RemotePaths.isValidName(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true, isError = name.isNotEmpty() && !valid,
                supportingText = if (name.isNotEmpty() && !valid) ({ Text("Nome non valido (niente / o ..)") }) else null,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = valid) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorScreen(viewModel: SftpViewModel, ed: SftpViewModel.Editor, conflict: Boolean) {
    var confirmClose by remember { mutableStateOf(false) }
    val close = { if (ed.dirty) confirmClose = true else viewModel.closeEditor() }
    BackHandler(onBack = close)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text((if (ed.dirty) "● " else "") + ed.entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Chiudi") } },
                actions = {
                    IconButton(onClick = { viewModel.save() }, enabled = ed.dirty && !ed.saving) { Icon(Icons.Filled.Save, "Salva") }
                },
            )
        },
    ) { padding ->
        TextField(
            value = ed.text,
            onValueChange = viewModel::editText,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.padding(padding).fillMaxSize().imePadding(),
        )
    }

    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text("Modifiche non salvate") },
        text = { Text("Chiudere senza salvare?") },
        confirmButton = { TextButton(onClick = { confirmClose = false; viewModel.closeEditor() }) { Text("Scarta") } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Annulla") } },
    )
    if (conflict) AlertDialog(
        onDismissRequest = viewModel::dismissConflict,
        title = { Text("File modificato sul server") },
        text = { Text("Qualcuno ha cambiato il file dopo che l'hai aperto. Salvando sovrascriverai quelle modifiche.") },
        confirmButton = { TextButton(onClick = { viewModel.save(force = true) }) { Text("Sovrascrivi", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = viewModel::dismissConflict) { Text("Annulla") } },
    )
}
