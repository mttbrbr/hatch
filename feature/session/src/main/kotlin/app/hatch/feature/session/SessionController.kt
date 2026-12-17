package app.hatch.feature.session

import app.hatch.core.data.KnownHostRepository
import app.hatch.core.model.AuthMethod
import app.hatch.core.model.KnownHostKey
import app.hatch.core.model.PresentedHostKey
import app.hatch.core.model.Server
import app.hatch.core.transport.ConnectResult
import app.hatch.core.transport.Credentials
import app.hatch.core.transport.SshConnection
import app.hatch.core.transport.SshConnector
import app.hatch.core.transport.TerminalChannel
import app.hatch.core.transport.TransportError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.InputStreamReader

sealed interface SessionState {
    data object Connecting : SessionState
    class HostKeyUnknown(val presented: PresentedHostKey) : SessionState
    class HostKeyChanged(val presented: PresentedHostKey, val known: List<KnownHostKey>) : SessionState
    data class NeedPassword(val retry: Boolean) : SessionState
    data object Authenticating : SessionState
    data object Connected : SessionState
    data class Failed(val message: String) : SessionState
    data class Closed(val message: String) : SessionState
}

/** Drives one SSH session: connect → host key → auth → shell. Survives UI recreation. */
class SessionController(
    val server: Server,
    private val knownHosts: KnownHostRepository,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Connecting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _output = MutableStateFlow("")
    val output: StateFlow<String> = _output.asStateFlow()

    private var connection: SshConnection? = null
    private var channel: TerminalChannel? = null
    private var job: Job? = null
    private val raw = RawOutput()

    val isFinished get() = state.value is SessionState.Closed

    fun start() = launch { connect() }

    fun retry() = launch { connect() }

    fun acceptHostKey() {
        val s = state.value as? SessionState.HostKeyUnknown ?: return
        launch {
            knownHosts.trust(s.presented)
            connect()
        }
    }

    /** Takes ownership of [password] and wipes it. */
    fun submitPassword(password: CharArray) = launch {
        authenticate(Credentials.Password(password))
    }

    fun send(bytes: ByteArray) {
        val ch = channel ?: return
        scope.launch(Dispatchers.IO) { runCatching { ch.write(bytes) } }
    }

    fun close(message: String = "Disconnesso") {
        job?.cancel()
        channel?.close(); channel = null
        connection?.close(); connection = null
        _state.value = SessionState.Closed(message)
    }

    private fun launch(block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { block() }
    }

    private suspend fun connect() {
        connection?.close(); connection = null
        _state.value = SessionState.Connecting
        val known = knownHosts.find(server.host, server.port)
        when (val r = SshConnector.connect(server.host, server.port, known)) {
            is ConnectResult.HostKeyUnknown -> _state.value = SessionState.HostKeyUnknown(r.presented)
            is ConnectResult.HostKeyChanged -> _state.value = SessionState.HostKeyChanged(r.presented, r.known)
            is ConnectResult.Failed -> _state.value = SessionState.Failed(r.error.message ?: "Errore")
            is ConnectResult.Connected -> {
                connection = r.connection
                when (server.authMethod) {
                    AuthMethod.NONE -> authenticate(Credentials.None)
                    // Keys arrive in stage 4; until then fall back to password.
                    else -> _state.value = SessionState.NeedPassword(retry = false)
                }
            }
        }
    }

    private suspend fun authenticate(credentials: Credentials) {
        _state.value = SessionState.Authenticating
        // Server may drop us after a failed attempt: reconnect silently (host key is already trusted).
        if (connection?.isConnected != true) {
            connect()
            if (connection == null) {
                if (credentials is Credentials.Password) credentials.chars.fill('\u0000')
                return
            }
            _state.value = SessionState.Authenticating
        }
        val conn = connection!!
        try {
            conn.authenticate(server.username, credentials)
            conn.banner?.let { appendText(it + "\n") }
            val ch = conn.openShell(term = "dumb", cols = 80, rows = 24)
            channel = ch
            _state.value = SessionState.Connected
            readLoop(ch)
        } catch (e: TransportError) {
            _state.value = if (e.kind == TransportError.Kind.AUTH_FAILED && credentials is Credentials.Password) {
                SessionState.NeedPassword(retry = true)
            } else {
                SessionState.Failed(e.message ?: "Errore")
            }
        }
    }

    private suspend fun readLoop(ch: TerminalChannel) {
        val reader = InputStreamReader(ch.input, Charsets.UTF_8)
        val buf = CharArray(8192)
        try {
            while (true) {
                val n = runInterruptible(Dispatchers.IO) { reader.read(buf) }
                if (n < 0) break
                synchronized(raw) { raw.append(buf, n); _output.value = raw.text }
            }
            close("Sessione terminata dal server")
        } catch (e: Exception) {
            if (state.value is SessionState.Connected) close("Connessione persa")
        }
    }

    private fun appendText(s: String) = synchronized(raw) {
        val c = s.toCharArray(); raw.append(c, c.size); _output.value = raw.text
    }
}

/** App-wide owner of sessions, so they survive rotation and screen changes. */
class SessionManager(
    private val servers: app.hatch.core.data.ServerRepository,
    private val knownHosts: KnownHostRepository,
    private val scope: CoroutineScope,
) {
    private val sessions = mutableMapOf<Long, SessionController>()

    suspend fun open(serverId: Long): SessionController? {
        sessions[serverId]?.takeUnless { it.isFinished }?.let { return it }
        val server = servers.get(serverId) ?: return null
        return SessionController(server, knownHosts, scope).also {
            sessions[serverId] = it
            it.start()
        }
    }

    fun close(serverId: Long) {
        sessions.remove(serverId)?.close()
    }
}
