package app.hatch.core.transport

import kotlinx.coroutines.Dispatchers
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

    /** Throws [TransportError] with kind AUTH_FAILED on rejection. Wipes password chars afterwards. */
    suspend fun authenticate(username: String, credentials: Credentials) = runInterruptible(Dispatchers.IO) {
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

    override fun close() {
        runCatching { client.disconnect() }
    }

    /** Hands the password to sshj without retries; sshj copies what it needs. */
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

    override fun resize(cols: Int, rows: Int) {
        runCatching { shell.changeWindowDimensions(cols, rows, 0, 0) }
    }

    override fun close() {
        runCatching { shell.close() }
        runCatching { session.close() }
    }
}
