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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.model.KnownHostKey
import app.hatch.core.model.PresentedHostKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(controller: SessionController, onExit: () -> Unit) {
    val state by controller.state.collectAsStateWithLifecycle()
    val output by controller.output.collectAsStateWithLifecycle()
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
                actions = { IconButton(onClick = exit) { Icon(Icons.Filled.Close, "Disconnetti") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF101214))) {
                OutputView(output)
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
            if (state == SessionState.Connected) InputBar(controller)
        }
    }

    when (val s = state) {
        is SessionState.HostKeyUnknown -> HostKeyUnknownDialog(s.presented, controller::acceptHostKey, exit)
        is SessionState.HostKeyChanged -> HostKeyChangedDialog(s.presented, s.known, exit)
        is SessionState.NeedPassword -> PasswordDialog(controller.server.address, s.retry, controller::submitPassword, exit)
        else -> Unit
    }
}

private fun statusLabel(s: SessionState) = when (s) {
    SessionState.Connecting -> "Connessione…"
    is SessionState.HostKeyUnknown -> "Verifica host key"
    is SessionState.HostKeyChanged -> "Host key cambiata: bloccato"
    is SessionState.NeedPassword -> "Password richiesta"
    SessionState.Authenticating -> "Autenticazione…"
    SessionState.Connected -> "Connesso"
    is SessionState.Failed -> "Errore"
    is SessionState.Closed -> "Disconnesso"
}

@Composable
private fun OutputView(text: String) {
    val scroll = rememberScrollState()
    LaunchedEffect(text) { scroll.scrollTo(scroll.maxValue) }
    SelectionContainer {
        Text(
            text = text,
            color = Color(0xFFE6E6E6),
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(8.dp),
        )
    }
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

/** Stage-2 line input; replaced by direct terminal input + key bar later. */
@Composable
private fun InputBar(controller: SessionController) {
    var line by remember { mutableStateOf("") }
    val submit = { controller.send((line + "\r").toByteArray()); line = "" }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { controller.send(byteArrayOf(3)) }) { Text("Ctrl+C") }
            FilledTonalButton(onClick = { controller.send(byteArrayOf(4)) }) { Text("Ctrl+D") }
            FilledTonalButton(onClick = { controller.send(byteArrayOf(9)) }) { Text("Tab") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = line,
                onValueChange = { line = it },
                singleLine = true,
                placeholder = { Text("Comando") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = submit) { Icon(Icons.AutoMirrored.Filled.Send, "Invia") }
        }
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
private fun PasswordDialog(address: String, retry: Boolean, onSubmit: (CharArray) -> Unit, onCancel: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit = {
        if (pw.isNotEmpty()) {
            onSubmit(pw.toCharArray())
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
            }
        },
        confirmButton = { TextButton(onClick = submit, enabled = pw.isNotEmpty()) { Text("Connetti") } },
        dismissButton = { TextButton(onClick = { pw = ""; onCancel() }) { Text("Annulla") } },
    )
}
