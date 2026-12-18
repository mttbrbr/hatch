package app.hatch.feature.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.data.SnippetRepository
import app.hatch.core.model.KnownHostKey
import app.hatch.core.model.PresentedHostKey
import app.hatch.core.security.BiometricGate
import app.hatch.core.security.rememberAuthorizer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(
    controller: SessionController,
    snippets: SnippetRepository,
    onOpenFiles: () -> Unit,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val keys = remember { TerminalKeys() }
    var showSnippets by remember { mutableStateOf(false) }
    val exit = { controller.close(); onExit() }
    BackHandler(onBack = exit)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(controller.server.displayName)
                        Text(
                            statusLabel(state),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (state == SessionState.Connected) {
                        IconButton(onClick = { showSnippets = true }) { Icon(Icons.Filled.Bolt, "Snippet") }
                        IconButton(onClick = onOpenFiles) { Icon(Icons.Filled.Folder, "File (SFTP)") }
                    }
                    IconButton(onClick = exit) { Icon(Icons.Filled.Close, "Disconnetti") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                TerminalPane(controller, keys, Modifier.fillMaxSize())
                when (val s = state) {
                    SessionState.Connecting, SessionState.Authenticating ->
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    is SessionState.Failed -> Message(s.message, Modifier.align(Alignment.Center)) {
                        OutlinedButton(onClick = exit) { Text("Chiudi") }
                        Button(onClick = controller::retry) { Text("Riprova") }
                    }
                    is SessionState.Closed -> Message(s.message, Modifier.align(Alignment.BottomCenter)) {
                        OutlinedButton(onClick = onExit) { Text("Esci") }
                        Button(onClick = controller::retry) { Text("Riconnetti") }
                    }
                    else -> Unit
                }
            }
            if (state == SessionState.Connected) ExtraKeysBar(keys, Modifier.navigationBarsPadding())
        }
    }

    if (showSnippets) SnippetsSheet(
        serverId = controller.server.id,
        repo = snippets,
        onSend = { controller.send(it.toInput()) },
        onDismiss = { showSnippets = false },
    )

    val authorizer = rememberAuthorizer()
    val biometricReady = remember { BiometricGate.availability(context) == BiometricGate.Availability.READY }
    LaunchedEffect(state) {
        (state as? SessionState.NeedBiometric)?.let { s ->
            controller.onBiometric(authorizer.authorize(s.title, s.subtitle, s.cipher))
        }
    }

    when (val s = state) {
        is SessionState.HostKeyUnknown -> HostKeyUnknownDialog(s.presented, controller::acceptHostKey, exit)
        is SessionState.HostKeyChanged -> HostKeyChangedDialog(s.presented, s.known, exit)
        is SessionState.NeedPassword -> PasswordDialog(
            controller.server.address, s.retry, s.note, biometricReady, controller::submitPassword, exit,
        )
        else -> Unit
    }
}

private fun statusLabel(s: SessionState) = when (s) {
    SessionState.Connecting -> "Connessione…"
    is SessionState.HostKeyUnknown -> "Verifica host key"
    is SessionState.HostKeyChanged -> "Host key cambiata: bloccato"
    is SessionState.NeedPassword -> "Password richiesta"
    is SessionState.NeedBiometric -> "Sblocco con impronta"
    SessionState.Authenticating -> "Autenticazione…"
    SessionState.Connected -> "Connesso"
    is SessionState.Failed -> "Errore"
    is SessionState.Closed -> "Disconnesso"
}

@Composable
private fun Message(text: String, modifier: Modifier, buttons: @Composable () -> Unit) {
    Column(
        modifier
            .padding(16.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
    }
}

@Composable
private fun Fingerprint(label: String, value: String, color: Color = Color.Unspecified) {
    Text(label, style = MaterialTheme.typography.labelMedium)
    Text(value, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = color)
}

@Composable
private fun HostKeyUnknownDialog(key: PresentedHostKey, onTrust: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        icon = { Icon(Icons.Filled.VerifiedUser, null) },
        title = { Text("Prima connessione") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Non ti sei mai collegato a ${key.host}:${key.port}. Verifica che l'impronta coincida con quella del server prima di fidarti.")
                Fingerprint(key.keyType, key.fingerprint)
                Text(
                    "Sul server: ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onTrust) { Text("Fidati e connetti") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Annulla") } },
    )
}

@Composable
private fun HostKeyChangedDialog(key: PresentedHostKey, known: List<KnownHostKey>, onClose: () -> Unit) {
    val err = MaterialTheme.colorScheme.error
    AlertDialog(
        onDismissRequest = {},
        icon = { Icon(Icons.Filled.GppBad, null, tint = err) },
        title = { Text("Host key cambiata: connessione bloccata", color = err) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${key.host}:${key.port} si è presentato con una chiave diversa da quella salvata. " +
                        "Potrebbe esserci qualcuno in mezzo che intercetta la connessione.",
                    fontWeight = FontWeight.Medium,
                )
                known.forEach { Fingerprint("Salvata (${it.keyType})", it.fingerprint) }
                Fingerprint("Ricevuta (${key.keyType})", key.fingerprint, err)
                Text(
                    "Se hai reinstallato il server o rigenerato le chiavi, verifica la nuova impronta sul server " +
                        "e poi usa \"Dimentica host key\" dal menu del server.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Chiudi") } },
    )
}

@Composable
private fun PasswordDialog(
    address: String,
    retry: Boolean,
    note: String?,
    canRemember: Boolean,
    onSubmit: (CharArray, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var pw by remember { mutableStateOf("") }
    var rememberIt by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit = {
        if (pw.isNotEmpty()) {
            onSubmit(pw.toCharArray(), rememberIt)
            pw = ""
        }
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Password") },
        text = {
            Column {
                Text(address, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    singleLine = true,
                    isError = retry,
                    supportingText = if (retry) ({ Text("Password errata, riprova") }) else null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    modifier = Modifier.focusRequester(focus),
                )
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                if (canRemember) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rememberIt, onCheckedChange = { rememberIt = it })
                    Text("Ricorda, protetta dall'impronta", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = submit, enabled = pw.isNotEmpty()) { Text("Connetti") } },
        dismissButton = { TextButton(onClick = { pw = ""; onCancel() }) { Text("Annulla") } },
    )
}
