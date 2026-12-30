package app.hatch.feature.keys

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import app.hatch.core.model.RandomArt
import app.hatch.core.ui.FingerprintChunks
import app.hatch.core.ui.Hatch
import app.hatch.core.ui.Kicker
import app.hatch.core.ui.NeonTag
import app.hatch.core.ui.RandomArtView
import app.hatch.core.ui.neonGlow
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.keys.SshKeys
import app.hatch.core.model.StoredKey
import app.hatch.core.security.BiometricGate
import app.hatch.core.security.rememberAuthorizer
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeysScreen(viewModel: KeysViewModel, onBack: () -> Unit) {
    val keys by viewModel.keys.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val auth = rememberAuthorizer()
    val availability = remember { BiometricGate.availability(context) }

    var menu by remember { mutableStateOf(false) }
    var showGenerate by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<StoredKey?>(null) }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); viewModel.message.value = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SSH keys") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (availability == BiometricGate.Availability.READY) {
                Column {
                    ExtendedFloatingActionButton(
                        onClick = { menu = true },
                        containerColor = Hatch.palette.accent,
                        contentColor = Color.Black,
                        modifier = Modifier.neonGlow(Hatch.palette.glow(0.45f), 16.dp, 16.dp),
                        icon = { Icon(Icons.Filled.Add, null) },
                        text = { Text("chiave", fontWeight = FontWeight.Bold) },
                    )
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Generate ed25519") }, onClick = { menu = false; showGenerate = true })
                        DropdownMenuItem(text = { Text("Import existing key") }, onClick = { menu = false; showImport = true })
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 96.dp)) {
            if (availability != BiometricGate.Availability.READY) item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.padding(16.dp),
                ) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.Warning, null)
                        Text(
                            "Keys are protected by your fingerprint. Enroll a fingerprint in the Android " +
                                "security settings to generate or import keys."
                        )
                    }
                }
            }
            item { VaultCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            items(keys.orEmpty(), key = { it.id }) { k ->
                KeyCard(k, Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { selected = k }
            }
        }
    }

    if (showGenerate) GenerateDialog(
        onDismiss = { showGenerate = false },
        onGenerate = { name -> showGenerate = false; viewModel.generate(name, "hatch-$name", auth) },
    )
    if (showImport) ImportDialog(viewModel, onDismiss = { showImport = false; viewModel.resetImport() }) { name, text, pass ->
        viewModel.import(name, text, pass, auth)
    }
    selected?.let { k -> KeyDetails(k, viewModel, onDismiss = { selected = null }) }
}

/** What protects the keys, in one glance. */
@Composable
private fun VaultCard(modifier: Modifier) {
    val p = Hatch.palette
    Column(
        modifier
            .fillMaxWidth()
            .border(1.dp, p.accentLine, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .neonGlow(p.glow(0.35f), 14.dp, 12.dp, stroke = true)
                    .border(1.dp, p.accentLine, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Fingerprint, null, tint = p.accent) }
            Column(Modifier.padding(start = 14.dp)) {
                Text("Encrypted in the phone's secure chip.", style = MaterialTheme.typography.bodySmall, color = p.text)
                Text("Fingerprint required for every use.", style = MaterialTheme.typography.bodySmall, color = p.accent)
            }
        }
        Text(
            "They cannot be exported: only the public key is shared. " +
                "If you enroll a new fingerprint, existing keys become unusable (this is intentional).",
            style = MaterialTheme.typography.labelSmall,
            color = p.textMuted,
        )
    }
}

@Composable
private fun KeyCard(k: StoredKey, modifier: Modifier, onClick: () -> Unit) {
    val p = Hatch.palette
    val shape = RoundedCornerShape(16.dp)
    val ed = k.type == "ssh-ed25519"
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.surface)
            .border(1.dp, p.hairline, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(k.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
            val (label, bits) = RandomArt.describe(k.publicBlob)
            NeonTag(if (ed) label else "$label $bits", if (ed) p.accent else p.textMuted, outline = if (ed) p.accentLine else p.outline)
        }
        FingerprintChunks(k.fingerprint)
        Text(
            "created " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(k.createdAt)),
            style = MaterialTheme.typography.labelSmall,
            color = p.textFaint,
        )
    }
}

@Composable
private fun GenerateDialog(onDismiss: () -> Unit, onGenerate: (String) -> Unit) {
    var name by remember { mutableStateOf(Build.MODEL.replace(' ', '-').lowercase()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New ed25519 key") },
        text = {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
        },
        confirmButton = { TextButton(onClick = { onGenerate(name.trim()) }, enabled = name.isNotBlank()) { Text("Generate") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ImportDialog(viewModel: KeysViewModel, onDismiss: () -> Unit, onImport: (String, String, CharArray?) -> Unit) {
    val ui by viewModel.importUi.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var fileNote by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            // Cap the size: private keys are a few KB.
            context.contentResolver.openInputStream(uri)?.use { s ->
                // InputStream.readNBytes needs API 33, the app supports API 30.
                val bytes = ByteArray(64 * 1024)
                var size = 0
                while (size < bytes.size) {
                    val read = s.read(bytes, size, bytes.size - size)
                    if (read < 0) break
                    size += read
                }
                text = String(bytes, 0, size, Charsets.UTF_8)
                bytes.fill(0)
            }
            fileNote = true
        }
    }

    LaunchedEffect(ui) {
        if (ui == KeysViewModel.ImportUi.Done) {
            clearClipboardIfKey(context)
            onDismiss()
        }
    }

    val needsPass = ui == KeysViewModel.ImportUi.NeedsPassphrase || ui == KeysViewModel.ImportUi.WrongPassphrase
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Import key") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; viewModel.resetImport() },
                    label = { Text("Private key") },
                    placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 9.sp),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 180.dp),
                )
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Choose file…") }
                if (fileNote) Text(
                    "After importing, delete the file from the phone: the copy in Hatch is encrypted, the file is not.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                if (needsPass) OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Key passphrase") },
                    singleLine = true,
                    isError = ui == KeysViewModel.ImportUi.WrongPassphrase,
                    supportingText = if (ui == KeysViewModel.ImportUi.WrongPassphrase) ({ Text("Wrong passphrase") }) else null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                (ui as? KeysViewModel.ImportUi.Error)?.let { Text(it.text, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImport(name.trim(), text, if (needsPass) pass.toCharArray() else null); pass = "" },
                enabled = name.isNotBlank() && text.isNotBlank(),
            ) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = { text = ""; pass = ""; onDismiss() }) { Text("Cancel") } },
    )
}

/** If the user pasted the private key, do not leave it in the clipboard. */
private fun clearClipboardIfKey(context: Context) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: return
    if ("PRIVATE KEY" in clip || clip.startsWith("PuTTY-User-Key-File")) cm.clearPrimaryClip()
}

@Composable
private fun KeyDetails(key: StoredKey, viewModel: KeysViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<List<String>?>(null) }
    val line = SshKeys.publicLine(key.type, key.publicBlob, key.comment)
    val install = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && echo '$line' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(key.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                RandomArtView(key.publicBlob, Modifier.align(Alignment.CenterHorizontally))
                FingerprintChunks(key.fingerprint)
                Kicker("Public key", Modifier.padding(top = 6.dp))
                SelectionContainer { Text(line, fontFamily = FontFamily.Monospace, fontSize = 10.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { copy(context, line) }) { Text("Copy") }
                    OutlinedButton(onClick = { copy(context, install) }) { Text("Copy command") }
                }
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, line)
                    context.startActivity(Intent.createChooser(send, "Share public key"))
                }) { Text("Share public key") }
                Text(
                    "\"Copy command\" copies the command to paste on the server to authorize this key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = { scope.launch { confirmDelete = viewModel.serversUsing(key.id) } }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
    )

    confirmDelete?.let { users ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${key.name}?") },
            text = {
                Text(
                    "The private key will be destroyed and cannot be recovered." +
                        if (users.isNotEmpty()) "\n\nUsed by: ${users.joinToString()}. You will no longer be able to connect to these servers with this key." else ""
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(key); confirmDelete = null; onDismiss() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Public key", text))
}
