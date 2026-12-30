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
import app.hatch.core.ui.FingerprintChunks
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.OpenInBrowser
import app.hatch.core.model.BannerLinks
import app.hatch.core.ui.GhostButton
import app.hatch.core.ui.GlowButton
import app.hatch.core.ui.Hatch
import app.hatch.core.ui.HatchFonts
import app.hatch.core.ui.Kicker
import app.hatch.core.ui.NeonDialog
import app.hatch.core.ui.RandomArtView
import app.hatch.core.ui.StatusDot
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TopAppBarDefaults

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
            val p = Hatch.palette
            val live = state == SessionState.Connected
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(if (live) p.accent else statusColor(state), glowing = live)
                            Text(
                                controller.server.displayName,
                                Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                        Text(
                            if (live) controller.server.address else statusLabel(state),
                            style = MaterialTheme.typography.labelSmall,
                            color = p.textFaint,
                            maxLines = 1,
                        )
                    }
                },
                actions = {
                    if (live) {
                        IconButton(onClick = { showSnippets = true }) { Icon(Icons.Filled.Bolt, "Snippet", tint = p.accent) }
                        IconButton(onClick = onOpenFiles) { Icon(Icons.Filled.Folder, "File (SFTP)", tint = p.textMuted) }
                    }
                    IconButton(onClick = exit) { Icon(Icons.Filled.Close, "Disconnetti", tint = p.textMuted) }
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
                        GhostButton("Chiudi", exit)
                        GlowButton("Riprova", { controller.retry() })
                    }
                    is SessionState.Closed -> Message(s.message, Modifier.align(Alignment.BottomCenter)) {
                        GhostButton("Esci", onExit)
                        GlowButton("Riconnetti", { controller.retry() })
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
        is SessionState.AwaitingApproval -> ApprovalDialog(s.url, exit)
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
    is SessionState.AwaitingApproval -> "In attesa di approvazione Tailscale"
    SessionState.Connected -> "Connesso"
    is SessionState.Failed -> "Errore"
    is SessionState.Closed -> "Disconnesso"
}

@Composable
private fun statusColor(s: SessionState): Color {
    val p = Hatch.palette
    return when (s) {
        is SessionState.HostKeyChanged, is SessionState.Failed -> p.danger
        is SessionState.Closed -> p.textFaint
        else -> p.warning
    }
}

@Composable
private fun Message(text: String, modifier: Modifier, buttons: @Composable () -> Unit) {
    Column(
        modifier
            .padding(16.dp)
            .background(Hatch.palette.surface, RoundedCornerShape(18.dp))
            .border(1.dp, Hatch.palette.outline, RoundedCornerShape(18.dp))
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
    }
}

/** Randomart + grouped fingerprint, side by side with what to run on the server. */
@Composable
private fun KeyPicture(label: String, blob: ByteArray, fingerprint: String, alarm: Boolean = false) {
    val p = Hatch.palette
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, if (alarm) p.danger.copy(alpha = 0.4f) else p.hairline, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Kicker(label, Modifier.fillMaxWidth(), color = if (alarm) p.danger else p.textFaint)
        RandomArtView(blob, alarm = alarm)
        FingerprintChunks(fingerprint, Modifier.fillMaxWidth(), alarm = alarm)
    }
}

@Composable
private fun HostKeyUnknownDialog(key: PresentedHostKey, onTrust: () -> Unit, onCancel: () -> Unit) {
    val p = Hatch.palette
    NeonDialog(
        icon = Icons.Filled.VerifiedUser,
        kicker = "Prima connessione",
        title = "${key.host}:${key.port}",
        buttons = {
            GhostButton("Annulla", onCancel, Modifier.weight(1f))
            GlowButton("Fidati e connetti", onTrust, Modifier.weight(1.4f))
        },
    ) {
        Text(
            "Non ti sei mai collegato a questo server. Confronta impronta e disegno con quelli del server prima di fidarti.",
            style = MaterialTheme.typography.bodyMedium,
            color = p.textMuted,
        )
        KeyPicture(key.keyType, key.blob, key.fingerprint)
        Text(
            "Sul server: ssh-keygen -lvf /etc/ssh/ssh_host_ed25519_key.pub",
            fontFamily = HatchFonts.mono,
            fontSize = 11.sp,
            color = p.textFaint,
        )
    }
}

@Composable
private fun HostKeyChangedDialog(key: PresentedHostKey, known: List<KnownHostKey>, onClose: () -> Unit) {
    val p = Hatch.palette
    NeonDialog(
        icon = Icons.Filled.GppBad,
        kicker = "Connessione bloccata",
        title = "La chiave del server è cambiata",
        tone = p.danger,
        buttons = { GhostButton("Chiudi", onClose, Modifier.weight(1f)) },
    ) {
        Text(
            "${key.host}:${key.port} si è presentato con una chiave diversa da quella salvata. " +
                "Potrebbe esserci qualcuno in mezzo che intercetta la connessione.",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = p.text,
        )
        KeyPicture("Ricevuta · ${key.keyType}", key.blob, key.fingerprint, alarm = true)
        known.forEach { KeyPicture("Salvata · ${it.keyType}", it.blob, it.fingerprint) }
        Text(
            "Se hai reinstallato il server o rigenerato le chiavi, verifica la nuova impronta sul server " +
                "e poi usa «Dimentica host key» dal menu del server.",
            style = MaterialTheme.typography.bodySmall,
            color = p.textMuted,
        )
    }
}

/**
 * Tailscale SSH "check": the server waits until the user signs in at [url]. The link comes
 * from the (host-verified) server, is https-only, and opens only when the user taps.
 */
@Composable
private fun ApprovalDialog(url: String, onCancel: () -> Unit) {
    val p = Hatch.palette
    val context = LocalContext.current
    var opened by remember(url) { mutableStateOf(false) }
    NeonDialog(
        icon = Icons.Filled.OpenInBrowser,
        kicker = "Tailscale SSH",
        title = "Approva l'accesso",
        tone = p.secondary,
        buttons = {
            GhostButton("Annulla", onCancel, Modifier.weight(1f))
            GlowButton(if (opened) "Riapri link" else "Apri nel browser", {
                opened = true
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }, Modifier.weight(1.4f), color = p.secondary)
        },
    ) {
        Text(
            "Il server chiede di confermare la tua identità Tailscale. Accedi nel browser: " +
                "Hatch resta in attesa e si collega da solo appena approvi.",
            style = MaterialTheme.typography.bodyMedium,
            color = p.textMuted,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .border(1.dp, p.secondary.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Kicker("Link", color = p.textFaint)
            Text(BannerLinks.host(url), style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(url, fontFamily = HatchFonts.mono, fontSize = 11.sp, color = p.secondary)
        }
        if (opened) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = p.secondary)
            Text("In attesa dell'approvazione…", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelMedium, color = p.textMuted)
        }
    }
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
