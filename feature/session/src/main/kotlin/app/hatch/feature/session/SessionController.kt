package app.hatch.feature.session

import app.hatch.core.data.KnownHostRepository
import app.hatch.core.data.SecretRepository
import app.hatch.core.keys.SshKeys
import app.hatch.core.model.StoredKey
import app.hatch.core.model.StoredPassword
import app.hatch.core.security.BiometricResult
import app.hatch.core.security.KeystoreVault
import app.hatch.core.security.Sealed
import app.hatch.core.security.SecretInvalidatedException
import javax.crypto.Cipher
import app.hatch.core.data.ServerRepository
import app.hatch.core.model.AuthMethod
import app.hatch.core.model.BannerLinks
import app.hatch.core.model.KnownHostKey
import app.hatch.core.model.PresentedHostKey
import app.hatch.core.model.Server
import app.hatch.core.transport.ConnectResult
import app.hatch.core.transport.Credentials
import app.hatch.core.transport.SshConnection
import app.hatch.core.transport.SshConnector
import app.hatch.core.transport.TerminalChannel
import app.hatch.core.transport.TransportError
import com.termux.terminal.TerminalSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

sealed interface SessionState {
    data object Connecting : SessionState
    class HostKeyUnknown(val presented: PresentedHostKey) : SessionState
    class HostKeyChanged(val presented: PresentedHostKey, val known: List<KnownHostKey>) : SessionState
    /** [note] explains why we ask again (e.g. saved password rejected). */
    data class NeedPassword(val retry: Boolean, val note: String? = null) : SessionState

    /** UI must run BiometricPrompt with [cipher] and report back via [SessionController.onBiometric]. */
    class NeedBiometric(val title: String, val subtitle: String, val cipher: Cipher) : SessionState
    data object Authenticating : SessionState

    /** Login held by the server until the user approves [url] in a browser (Tailscale SSH check). */
    data class AwaitingApproval(val url: String, val message: String) : SessionState
    data object Connected : SessionState
    data class Failed(val message: String) : SessionState
    data class Closed(val message: String) : SessionState
}

/** Drives one SSH session: connect → host key → auth → shell. Survives UI recreation. */
class SessionController(
    val server: Server,
    private val knownHosts: KnownHostRepository,
    private val secrets: SecretRepository,
    private val vault: KeystoreVault,
    private val scope: CoroutineScope,
) {
    /** What the pending biometric prompt is for. */
    private sealed interface Pending {
        class UnlockKey(val key: StoredKey) : Pending
        class UnlockPassword(val stored: StoredPassword) : Pending
        class SavePassword(val chars: CharArray) : Pending
    }

    private var pending: Pending? = null

    private val _state = MutableStateFlow<SessionState>(SessionState.Connecting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** Bridges emulator callbacks to whichever TerminalView is currently attached. */
    val bridge = TerminalBridge()

    /** A fresh emulator per connection attempt; the view re-attaches when it changes. */
    private val _terminal = MutableStateFlow(newTerminal())
    val terminal: StateFlow<TerminalSession> = _terminal.asStateFlow()

    private var connection: SshConnection? = null
    private var channel: TerminalChannel? = null
    private var job: Job? = null

    val isFinished get() = state.value is SessionState.Closed

    fun start() = launch { connect() }

    fun retry() = launch {
        if (!_terminal.value.isRunning) _terminal.value = newTerminal()
        connect()
    }

    fun acceptHostKey() {
        val s = state.value as? SessionState.HostKeyUnknown ?: return
        launch {
            knownHosts.trust(s.presented)
            connect()
        }
    }

    /** Takes ownership of [password] and wipes it. [remember] stores it encrypted behind biometrics. */
    fun submitPassword(password: CharArray, remember: Boolean = false) = launch {
        if (!remember) return@launch authenticate(Credentials.Password(password))
        val cipher = runCatching { vault.encryptCipher(KeystoreVault.passwordAlias(server.id)) }.getOrNull()
        if (cipher == null) return@launch authenticate(Credentials.Password(password))
        pending = Pending.SavePassword(password)
        _state.value = SessionState.NeedBiometric("Salva password", "Conferma con l'impronta per ricordarla", cipher)
    }

    fun onBiometric(result: BiometricResult) {
        val p = pending ?: return
        pending = null
        launch {
            when (result) {
                is BiometricResult.Success -> onUnlocked(p, result.cipher)
                else -> {
                    val msg = (result as? BiometricResult.Error)?.message
                    when (p) {
                        is Pending.UnlockKey -> _state.value = SessionState.Failed(msg ?: "Sblocco della chiave annullato")
                        is Pending.UnlockPassword -> _state.value = SessionState.NeedPassword(retry = false)
                        // Not saved; log in anyway with what was typed.
                        is Pending.SavePassword -> {
                            vault.delete(KeystoreVault.passwordAlias(server.id))
                            authenticate(Credentials.Password(p.chars))
                        }
                    }
                }
            }
        }
    }

    private suspend fun onUnlocked(p: Pending, cipher: Cipher) {
        when (p) {
            is Pending.UnlockKey -> {
                val pkcs8 = try {
                    vault.open(cipher, Sealed(p.key.iv, p.key.ciphertext), p.key.aad)
                } catch (e: Exception) {
                    _state.value = SessionState.Failed("Chiave danneggiata o manomessa: non utilizzabile")
                    return
                }
                val kp = try {
                    SshKeys.keyPair(p.key.type, pkcs8, p.key.publicBlob)
                } finally {
                    pkcs8.fill(0)
                }
                authenticate(Credentials.PublicKey(kp))
            }
            is Pending.UnlockPassword -> {
                val bytes = try {
                    vault.open(cipher, Sealed(p.stored.iv, p.stored.ciphertext), StoredPassword.aadFor(server))
                } catch (e: Exception) {
                    // Host/port/user changed since saving, or data tampered: never send it.
                    forgetSavedPassword()
                    _state.value = SessionState.NeedPassword(false, "Password salvata non valida per questo server: reinseriscila")
                    return
                }
                val chars = Secrets.utf8ToChars(bytes)
                bytes.fill(0)
                authenticate(Credentials.Password(chars), fromSaved = true)
            }
            is Pending.SavePassword -> {
                val bytes = Secrets.charsToUtf8(p.chars)
                try {
                    val sealed = vault.seal(cipher, bytes, StoredPassword.aadFor(server))
                    secrets.savePassword(StoredPassword(server.id, sealed.iv, sealed.ciphertext))
                } finally {
                    bytes.fill(0)
                }
                authenticate(Credentials.Password(p.chars), justSaved = true)
            }
        }
    }

    private suspend fun forgetSavedPassword() {
        secrets.deletePassword(server.id)
        vault.delete(KeystoreVault.passwordAlias(server.id))
    }

    /** Opens SFTP on the live connection; null if not connected. */
    suspend fun openFiles(): app.hatch.core.transport.RemoteFiles? {
        val conn = connection?.takeIf { state.value == SessionState.Connected && it.isAuthenticated } ?: return null
        return conn.openFiles()
    }

    /** Sends raw bytes as if typed (used by the extra-keys row). */
    fun send(bytes: ByteArray) = _terminal.value.write(bytes, 0, bytes.size)

    fun close(message: String = "Disconnesso") {
        job?.cancel()
        (pending as? Pending.SavePassword)?.chars?.fill('\u0000')
        pending = null
        _terminal.value.close()
        channel?.close(); channel = null
        connection?.close(); connection = null
        _state.value = SessionState.Closed(message)
    }

    private fun newTerminal() = TerminalSession(TRANSCRIPT_ROWS, bridge)

    private fun launch(block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { block() }
    }

    /** TCP + key exchange + host key check. Returns true when ready to authenticate. */
    private suspend fun openTransport(): Boolean {
        connection?.close(); connection = null
        _state.value = SessionState.Connecting
        val known = knownHosts.find(server.host, server.port)
        when (val r = SshConnector.connect(server.host, server.port, known)) {
            is ConnectResult.HostKeyUnknown -> _state.value = SessionState.HostKeyUnknown(r.presented)
            is ConnectResult.HostKeyChanged -> _state.value = SessionState.HostKeyChanged(r.presented, r.known)
            is ConnectResult.Failed -> _state.value = SessionState.Failed(r.error.message ?: "Errore")
            is ConnectResult.Connected -> {
                connection = r.connection
                return true
            }
        }
        return false
    }

    private suspend fun connect() {
        if (!openTransport()) return
        when (server.authMethod) {
            AuthMethod.NONE -> authenticate(Credentials.None)
            AuthMethod.KEY -> requestKeyUnlock()
            AuthMethod.PASSWORD -> requestPassword()
        }
    }

    private suspend fun requestKeyUnlock() {
        val key = server.keyId?.let { secrets.key(it) }
        if (key == null) {
            _state.value = SessionState.Failed("Chiave non trovata: scegline una nelle impostazioni del server")
            return
        }
        val cipher = try {
            vault.decryptCipher(KeystoreVault.keyAlias(key.id), Sealed(key.iv, key.ciphertext))
        } catch (e: SecretInvalidatedException) {
            _state.value = SessionState.Failed(
                "La chiave \"${key.name}\" non è più utilizzabile (è stata registrata una nuova impronta?). " +
                    "Generane una nuova e autorizzala sul server."
            )
            return
        }
        pending = Pending.UnlockKey(key)
        _state.value = SessionState.NeedBiometric("Sblocca chiave", "${key.name} → ${server.address}", cipher)
    }

    private suspend fun requestPassword() {
        val stored = secrets.password(server.id)
        if (stored == null) {
            _state.value = SessionState.NeedPassword(retry = false)
            return
        }
        val cipher = try {
            vault.decryptCipher(KeystoreVault.passwordAlias(server.id), Sealed(stored.iv, stored.ciphertext))
        } catch (e: SecretInvalidatedException) {
            forgetSavedPassword()
            _state.value = SessionState.NeedPassword(false, "La password salvata non è più accessibile: reinseriscila")
            return
        }
        pending = Pending.UnlockPassword(stored)
        _state.value = SessionState.NeedBiometric("Password salvata", server.address, cipher)
    }

    private suspend fun authenticate(credentials: Credentials, fromSaved: Boolean = false, justSaved: Boolean = false) {
        _state.value = SessionState.Authenticating
        // Server may drop us after a failed attempt: reconnect silently (host key is already trusted).
        if (connection?.isConnected != true) {
            if (!openTransport()) {
                if (credentials is Credentials.Password) credentials.chars.fill('\u0000')
                return
            }
            _state.value = SessionState.Authenticating
        }
        val conn = connection!!
        val term = _terminal.value
        try {
            conn.authenticate(server.username, credentials) { banner ->
                val url = BannerLinks.firstHttps(banner) ?: return@authenticate
                val st = _state.value
                if (st == SessionState.Authenticating || st is SessionState.AwaitingApproval) {
                    _state.value = SessionState.AwaitingApproval(url, banner.trim())
                }
            }
            conn.banner?.let { b ->
                val bytes = b.replace("\r\n", "\n").replace("\n", "\r\n").toByteArray()
                term.feed(bytes, bytes.size)
            }
            val ch = conn.openShell(term = "xterm-256color", cols = term.columns, rows = term.rows)
            channel = ch
            term.attachTransport(object : TerminalSession.Transport {
                override fun write(data: ByteArray, offset: Int, count: Int) = ch.write(data, offset, count)
                override fun resize(columns: Int, rows: Int) = ch.resize(columns, rows)
            })
            _state.value = SessionState.Connected
            readLoop(ch, term)
        } catch (e: TransportError) {
            val authFailed = e.kind == TransportError.Kind.AUTH_FAILED
            if (authFailed && (fromSaved || justSaved)) forgetSavedPassword()
            _state.value = when {
                authFailed && credentials is Credentials.Password -> SessionState.NeedPassword(
                    retry = true,
                    note = if (fromSaved) "La password salvata è stata rifiutata ed è stata eliminata" else null,
                )
                authFailed && credentials is Credentials.None -> SessionState.Failed(
                    "Tailscale SSH ha rifiutato l'accesso: controlla le regole SSH del tailnet " +
                        "o, se c'era un link da approvare, riprova e approvalo entro 10 minuti."
                )
                authFailed && credentials is Credentials.PublicKey ->
                    SessionState.Failed("Chiave rifiutata dal server: la chiave pubblica è in ~/.ssh/authorized_keys?")
                else -> SessionState.Failed(e.message ?: "Errore")
            }
        }
    }

    private suspend fun readLoop(ch: TerminalChannel, term: TerminalSession) {
        val buf = ByteArray(16 * 1024)
        val message = try {
            while (true) {
                val n = runInterruptible(Dispatchers.IO) { ch.input.read(buf) }
                if (n < 0) break
                runInterruptible(Dispatchers.IO) { term.feed(buf, n) }
            }
            "Sessione terminata dal server"
        } catch (e: Exception) {
            "Connessione persa"
        }
        if (state.value is SessionState.Connected) {
            term.finish(message)
            channel?.close(); channel = null
            connection?.close(); connection = null
            _state.value = SessionState.Closed(message)
        }
    }

    companion object {
        const val TRANSCRIPT_ROWS = 5000
    }
}

/** App-wide owner of sessions, so they survive rotation and leaving the app. */
class SessionManager(
    private val servers: ServerRepository,
    private val knownHosts: KnownHostRepository,
    private val secrets: SecretRepository,
    private val vault: KeystoreVault,
    private val scope: CoroutineScope,
) {
    private val sessions = MutableStateFlow<Map<Long, SessionController>>(emptyMap())

    /** Servers with a live shell; drives the foreground service. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val connected: StateFlow<List<Server>> = sessions
        .flatMapLatest { map ->
            if (map.isEmpty()) flowOf(emptyList())
            else combine(map.values.map { c -> c.state.map { c to it } }) { pairs ->
                pairs.filter { it.second == SessionState.Connected }.map { it.first.server }
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * Returns the live session for [serverId], or starts a new one. A session that is not
     * connected is discarded so edits to the server (host, user, key) always take effect.
     */
    suspend fun open(serverId: Long): SessionController? {
        sessions.value[serverId]?.let { existing ->
            if (existing.state.value == SessionState.Connected) return existing
            existing.close()
        }
        val server = servers.get(serverId) ?: return null
        return SessionController(server, knownHosts, secrets, vault, scope).also {
            sessions.value = sessions.value + (serverId to it)
            it.start()
        }
    }

    fun existing(serverId: Long): SessionController? = sessions.value[serverId]

    fun close(serverId: Long) {
        sessions.value[serverId]?.close()
        sessions.value = sessions.value - serverId
    }

    fun closeAll() {
        sessions.value.values.forEach { it.close() }
        sessions.value = emptyMap()
    }
}
