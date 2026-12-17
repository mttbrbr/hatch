package app.hatch.core.transport

import app.hatch.core.model.HostKeyCheck
import app.hatch.core.model.HostKeyPolicy
import app.hatch.core.model.KnownHostKey
import app.hatch.core.model.PresentedHostKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import net.schmizz.keepalive.KeepAliveProvider
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.transport.TransportException
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.PublicKey

object SshConnector {

    private val config by lazy {
        DefaultConfig().apply { keepAliveProvider = KeepAliveProvider.KEEP_ALIVE }
    }

    /**
     * Opens TCP + key exchange and verifies the host key against [known].
     * Never trusts an unknown key on its own: the caller asks the user, stores the key, and reconnects.
     */
    suspend fun connect(
        host: String,
        port: Int,
        known: List<KnownHostKey>,
        connectTimeoutMs: Int = 15_000,
    ): ConnectResult = runInterruptible(Dispatchers.IO) {
        val verifier = RecordingVerifier(known)
        val client = SSHClient(config)
        client.addHostKeyVerifier(verifier)
        client.connectTimeout = connectTimeoutMs
        try {
            client.connect(host, port)
            client.connection.keepAlive.keepAliveInterval = 20
            ConnectResult.Connected(SshConnection(client))
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            val presented = verifier.presented
            when (val check = verifier.check) {
                HostKeyCheck.Unknown -> ConnectResult.HostKeyUnknown(presented!!)
                is HostKeyCheck.Changed -> ConnectResult.HostKeyChanged(presented!!, check.known)
                else -> ConnectResult.Failed(mapError(e))
            }
        }
    }

    internal fun mapError(e: Throwable): TransportError {
        val root = generateSequence(e) { it.cause }.last()
        return when {
            root is UnknownHostException -> TransportError(TransportError.Kind.UNREACHABLE, "Host sconosciuto: ${root.message}", e)
            root is ConnectException || root is NoRouteToHostException ->
                TransportError(TransportError.Kind.UNREACHABLE, "Server non raggiungibile (${root.message}). Tailscale è attivo?", e)
            root is SocketTimeoutException -> TransportError(TransportError.Kind.TIMEOUT, "Timeout di connessione", e)
            e is TransportException -> TransportError(TransportError.Kind.PROTOCOL, "Errore SSH: ${e.message}", e)
            e is IOException -> TransportError(TransportError.Kind.UNREACHABLE, "Errore di rete: ${e.message}", e)
            else -> TransportError(TransportError.Kind.PROTOCOL, "Errore: ${e.message}", e)
        }
    }

    /** Captures the presented key and the policy decision so callers can show it. */
    private class RecordingVerifier(private val known: List<KnownHostKey>) : HostKeyVerifier {
        @Volatile var presented: PresentedHostKey? = null
        @Volatile var check: HostKeyCheck? = null

        override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
            val p = PresentedHostKey(hostname, port, KeyType.fromKey(key).toString(), blobOf(key))
            val c = HostKeyPolicy.check(known, p)
            presented = p
            check = c
            return c == HostKeyCheck.Trusted
        }

        // Prefer algorithms we already trust so negotiation picks the stored key type.
        override fun findExistingAlgorithms(hostname: String, port: Int): List<String> {
            val h = HostKeyPolicy.normalizeHost(hostname)
            return known.filter { it.host == h && it.port == port }.map { it.keyType }.distinct()
        }
    }

    internal fun blobOf(key: PublicKey): ByteArray = Buffer.PlainBuffer().putPublicKey(key).compactData
}
