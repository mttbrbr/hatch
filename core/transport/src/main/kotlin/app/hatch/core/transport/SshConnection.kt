package app.hatch.core.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.method.AuthKeyboardInteractive
import net.schmizz.sshj.userauth.method.AuthMethod
import net.schmizz.sshj.userauth.method.AuthNone
import net.schmizz.sshj.userauth.method.AuthPassword
import net.schmizz.sshj.userauth.method.AuthPublickey
import net.schmizz.sshj.userauth.method.PasswordResponseProvider
import net.schmizz.sshj.userauth.password.PasswordFinder
import net.schmizz.sshj.userauth.password.Resource
import java.io.Closeable
import java.io.InputStream

/** A connected, host-verified SSH transport. Owns the underlying client. */
class SshConnection internal constructor(private val client: SSHClient) : Closeable {

    val isConnected: Boolean get() = client.isConnected
    val isAuthenticated: Boolean get() = client.isAuthenticated

    /**
     * Throws [TransportError] with kind AUTH_FAILED on rejection. Wipes password chars afterwards.
     * [onBanner] sees each banner as it arrives, while auth is still pending: Tailscale SSH
     * "check" mode sends an approval link and holds the login until it is approved, so for
     * [Credentials.None] the wait is extended to [APPROVAL_TIMEOUT_MS].
     */
    suspend fun authenticate(
        username: String,
        credentials: Credentials,
        onBanner: (String) -> Unit = {},
    ) = coroutineScope {
        val watcher = launch(Dispatchers.Default) {
            var last = ""
            while (isActive) {
                val b = client.userAuth.banner.orEmpty() // volatile in sshj
                if (b.isNotBlank() && b != last) { last = b; onBanner(b) }
                delay(BANNER_POLL_MS)
            }
        }
        val transport = client.transport
        val normalTimeout = transport.timeoutMs
        if (credentials is Credentials.None) transport.timeoutMs = APPROVAL_TIMEOUT_MS
        try {
            runInterruptible(Dispatchers.IO) { authBlocking(username, credentials) }
        } finally {
            // Also covers cancellation before the blocking call started.
            if (credentials is Credentials.Password) credentials.chars.fill('\u0000')
            transport.timeoutMs = normalTimeout
            // Join so no banner callback can land after we return.
            withContext(NonCancellable) { watcher.cancelAndJoin() }
        }
    }

    private fun authBlocking(username: String, credentials: Credentials) {
        val methods: List<AuthMethod> = when (credentials) {
            is Credentials.Password -> {
                val finder = OneShotPassword(credentials.chars)
                // Some servers only allow keyboard-interactive for passwords.
                listOf(AuthPassword(finder), AuthKeyboardInteractive(PasswordResponseProvider(finder)))
            }
            is Credentials.PublicKey -> listOf(AuthPublickey(client.loadKeys(credentials.keyPair)))
            Credentials.None -> listOf(AuthNone())
        }
        try {
            client.auth(username, methods)
        } catch (e: UserAuthException) {
            throw TransportError(TransportError.Kind.AUTH_FAILED, "Autenticazione rifiutata", e)
        } catch (e: Exception) {
            throw SshConnector.mapError(e)
        } finally {
            if (credentials is Credentials.Password) credentials.chars.fill('\u0000')
        }
    }

    /** Server banner shown before login (e.g. Tailscale SSH check-mode URL), if any. */
    val banner: String? get() = client.userAuth.banner?.takeIf { it.isNotBlank() }

    suspend fun openShell(term: String, cols: Int, rows: Int): TerminalChannel = runInterruptible(Dispatchers.IO) {
        try {
            val session = client.startSession()
            // Best effort: many servers only accept LANG/LC_* via AcceptEnv.
            runCatching { session.setEnvVar("LANG", "en_US.UTF-8") }
            session.allocatePTY(term, cols, rows, 0, 0, emptyMap())
            SshShell(session, session.startShell())
        } catch (e: Exception) {
            throw SshConnector.mapError(e)
        }
    }

    /** Opens an SFTP channel on this connection (no second login). */
    suspend fun openFiles(): RemoteFiles = runInterruptible(Dispatchers.IO) {
        try {
            RemoteFiles(client.newSFTPClient())
        } catch (e: Exception) {
            throw SshConnector.mapError(e)
        }
    }

    /** Safe from any thread: the disconnect runs in the background. */
    override fun close() {
        SshIo.submit { client.disconnect() }
    }

    /** Hands the password to sshj without retries; sshj copies what it needs. */
    companion object {
        /** Time to open the browser and approve a Tailscale SSH check. */
        const val APPROVAL_TIMEOUT_MS = 10 * 60_000
        private const val BANNER_POLL_MS = 200L
    }

    private class OneShotPassword(private val chars: CharArray) : PasswordFinder {
        override fun reqPassword(resource: Resource<*>?): CharArray = chars.copyOf()
        override fun shouldRetry(resource: Resource<*>?) = false
    }
}

private class SshShell(private val session: Session, private val shell: Session.Shell) : TerminalChannel {
    override val input: InputStream get() = shell.inputStream
    override val isOpen: Boolean get() = shell.isOpen

    override fun write(bytes: ByteArray, offset: Int, count: Int) {
        shell.outputStream.apply { write(bytes, offset, count); flush() }
    }

    private val control = SshIo.serial("HatchSshControl")

    /** Non-blocking, any thread (the view calls it on the main thread when the keyboard opens). */
    override fun resize(cols: Int, rows: Int) {
        runCatching { control.execute { runCatching { shell.changeWindowDimensions(cols, rows, 0, 0) } } }
    }

    /** Non-blocking, any thread; runs after any pending resize. */
    override fun close() {
        runCatching {
            control.execute {
                runCatching { shell.close() }
                runCatching { session.close() }
            }
        }
        control.shutdown()
    }
}
