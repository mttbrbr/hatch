package app.hatch.core.model

import java.security.MessageDigest
import java.util.Base64

/** A server public key the user has explicitly trusted. */
data class KnownHostKey(
    val host: String,
    val port: Int,
    /** SSH key type, e.g. "ssh-ed25519". */
    val keyType: String,
    /** SSH wire-format public key blob. */
    val blob: ByteArray,
    val addedAt: Long = 0,
) {
    val fingerprint: String get() = Fingerprint.sha256(blob)

    override fun equals(other: Any?) = other is KnownHostKey && host == other.host && port == other.port &&
        keyType == other.keyType && blob.contentEquals(other.blob)

    override fun hashCode() = 31 * (31 * host.hashCode() + port) + blob.contentHashCode()
}

/** Key the server presented during key exchange. */
class PresentedHostKey(val host: String, val port: Int, val keyType: String, val blob: ByteArray) {
    val fingerprint: String get() = Fingerprint.sha256(blob)
    fun toKnown(now: Long) = KnownHostKey(HostKeyPolicy.normalizeHost(host), port, keyType, blob, now)
}

sealed interface HostKeyCheck {
    data object Trusted : HostKeyCheck

    /** First connection: user must confirm the fingerprint. */
    data object Unknown : HostKeyCheck

    /** Host has trusted keys but presented a different one: connection must be blocked. */
    data class Changed(val known: List<KnownHostKey>) : HostKeyCheck
}

object HostKeyPolicy {

    fun normalizeHost(host: String) = host.trim().trimEnd('.').lowercase()

    /**
     * Strict policy: a key is trusted only if it matches a stored key for the same host:port.
     * Any mismatch when keys exist is treated as a change (no fallback to other key types).
     */
    fun check(known: List<KnownHostKey>, presented: PresentedHostKey): HostKeyCheck {
        val host = normalizeHost(presented.host)
        val forHost = known.filter { it.host == host && it.port == presented.port }
        return when {
            forHost.isEmpty() -> HostKeyCheck.Unknown
            forHost.any { it.blob.contentEquals(presented.blob) } -> HostKeyCheck.Trusted
            else -> HostKeyCheck.Changed(forHost)
        }
    }
}

object Fingerprint {
    /** OpenSSH-style "SHA256:<base64 without padding>". */
    fun sha256(blob: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(blob)
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }
}
