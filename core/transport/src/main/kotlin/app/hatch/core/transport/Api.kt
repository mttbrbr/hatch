package app.hatch.core.transport

import app.hatch.core.model.KnownHostKey
import app.hatch.core.model.PresentedHostKey
import java.io.Closeable
import java.io.InputStream

/** Secret material for one authentication attempt. Callers must not keep it. */
sealed interface Credentials {
    /** Wiped by the transport after use. */
    class Password(val chars: CharArray) : Credentials

    /** Private key, already unlocked. The caller drops the reference right after auth. */
    class PublicKey(val keyPair: java.security.KeyPair) : Credentials

    /** "none" method (e.g. Tailscale SSH). */
    data object None : Credentials
}

sealed interface ConnectResult {
    class Connected(val connection: SshConnection) : ConnectResult
    class HostKeyUnknown(val presented: PresentedHostKey) : ConnectResult
    class HostKeyChanged(val presented: PresentedHostKey, val known: List<KnownHostKey>) : ConnectResult
    class Failed(val error: TransportError) : ConnectResult
}

/** Errors with user-presentable messages; never contains secrets. */
class TransportError(val kind: Kind, message: String, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind { UNREACHABLE, TIMEOUT, PROTOCOL, AUTH_FAILED, CLOSED }
}

/**
 * Interactive byte stream to a remote terminal. Implemented by SSH today;
 * mosh would provide another implementation later.
 */
interface TerminalChannel : Closeable {
    val input: InputStream
    fun write(bytes: ByteArray, offset: Int = 0, count: Int = bytes.size)
    fun resize(cols: Int, rows: Int)
    val isOpen: Boolean
}
