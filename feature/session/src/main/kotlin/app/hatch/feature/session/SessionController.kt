package app.hatch.feature.session

import app.hatch.core.data.KnownHostRepository
import app.hatch.core.data.ServerRepository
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

    /** Takes ownership of [password] and wipes it. */
    fun submitPassword(password: CharArray) = launch { authenticate(Credentials.Password(password)) }

    /** Sends raw bytes as if typed (used by the extra-keys row). */
    fun send(bytes: ByteArray) = _terminal.value.write(bytes, 0, bytes.size)

    fun close(message: String = "Disconnesso") {
        job?.cancel()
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
        val term = _terminal.value
        try {
            conn.authenticate(server.username, credentials)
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
            _state.value = if (e.kind == TransportError.Kind.AUTH_FAILED && credentials is Credentials.Password) {
                SessionState.NeedPassword(retry = true)
            } else {
                SessionState.Failed(e.message ?: "Errore")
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

    suspend fun open(serverId: Long): SessionController? {
        sessions.value[serverId]?.takeUnless { it.isFinished }?.let { return it }
        val server = servers.get(serverId) ?: return null
        return SessionController(server, knownHosts, scope).also {
            sessions.value = sessions.value + (serverId to it)
            it.start()
        }
    }

    fun close(serverId: Long) {
        sessions.value[serverId]?.close()
        sessions.value = sessions.value - serverId
    }

    fun closeAll() {
        sessions.value.values.forEach { it.close() }
        sessions.value = emptyMap()
    }
}
