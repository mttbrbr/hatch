package app.hatch.core.keys

import app.hatch.core.model.Fingerprint
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.userauth.password.PasswordFinder
import net.schmizz.sshj.userauth.password.Resource
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * Private key material in memory. [privatePkcs8] is secret: call [wipe] as soon as it is
 * sealed or used. Never log or persist it unencrypted.
 */
class SshKeyMaterial(
    /** SSH type, e.g. "ssh-ed25519". */
    val type: String,
    /** JCA algorithm used to rebuild the private key: "Ed25519", "RSA" or "EC". */
    val algorithm: String,
    val privatePkcs8: ByteArray,
    val publicBlob: ByteArray,
    val comment: String,
) {
    val publicLine: String get() = SshKeys.publicLine(type, publicBlob, comment)
    val fingerprint: String get() = Fingerprint.sha256(publicBlob)

    fun wipe() = privatePkcs8.fill(0)

    override fun toString() = "SshKeyMaterial($type, $fingerprint)" // never print key bytes
}

sealed interface ImportResult {
    class Success(val key: SshKeyMaterial) : ImportResult
    data object NeedsPassphrase : ImportResult
    data object WrongPassphrase : ImportResult
    data class Rejected(val reason: String) : ImportResult
}

object SshKeys {
    private val bc = BouncyCastleProvider()
    private const val MIN_RSA_BITS = 2048

    fun generateEd25519(comment: String): SshKeyMaterial {
        val kp = KeyPairGenerator.getInstance("Ed25519", bc).generateKeyPair()
        return fromKeyPair(kp, comment)
    }

    /** Parses an OpenSSH / PEM / PKCS#8 / PuTTY private key. [passphrase] is not wiped here. */
    fun import(text: String, passphrase: CharArray?, comment: String = ""): ImportResult {
        val trimmed = text.trim()
        if (!trimmed.contains("PRIVATE KEY") && !trimmed.startsWith("PuTTY-User-Key-File")) {
            return ImportResult.Rejected("Non sembra una chiave privata")
        }
        val finder = RecordingFinder(passphrase)
        val kp = try {
            val provider = SSHClient(DefaultConfig()).loadKeys(trimmed, null, finder)
            KeyPair(provider.public, provider.private)
        } catch (e: Exception) {
            return when {
                finder.asked && passphrase == null -> ImportResult.NeedsPassphrase
                finder.asked -> ImportResult.WrongPassphrase
                else -> ImportResult.Rejected("Formato non supportato")
            }
        }
        // Some formats yield garbage instead of failing on a wrong passphrase.
        if (kp.private == null || kp.public == null) {
            return if (finder.asked) ImportResult.WrongPassphrase else ImportResult.Rejected("Chiave incompleta")
        }
        val type = runCatching { KeyType.fromKey(kp.public).toString() }.getOrNull()
        reject(type, kp.public)?.let { return ImportResult.Rejected(it) }
        return ImportResult.Success(fromKeyPair(kp, comment))
    }

    /** Rebuilds a key pair for authentication. The caller wipes [material] afterwards. */
    fun toKeyPair(material: SshKeyMaterial): KeyPair {
        val factory = KeyFactory.getInstance(material.algorithm, bc)
        val private = factory.generatePrivate(PKCS8EncodedKeySpec(material.privatePkcs8))
        val public = Buffer.PlainBuffer(material.publicBlob).readPublicKey()
        return KeyPair(public, private)
    }

    fun publicLine(type: String, blob: ByteArray, comment: String): String {
        val c = sanitizeComment(comment)
        return "$type ${Base64.getEncoder().encodeToString(blob)}" + if (c.isNotEmpty()) " $c" else ""
    }

    /** Comments end up in shell commands (authorized_keys install): keep them inert. */
    fun sanitizeComment(comment: String): String =
        comment.trim().replace(' ', '-').filter { it.isLetterOrDigit() && it.code < 128 || it in "._@-" }.take(64)

    /** Rebuilds a key pair from decrypted storage. The caller wipes [pkcs8]. */
    fun keyPair(type: String, pkcs8: ByteArray, publicBlob: ByteArray): KeyPair =
        toKeyPair(SshKeyMaterial(type, algorithmFor(type), pkcs8, publicBlob, ""))

    private fun algorithmFor(type: String) = when (type) {
        "ssh-ed25519" -> "Ed25519"
        "ssh-rsa" -> "RSA"
        else -> "EC"
    }

    private fun reject(type: String?, public: PublicKey): String? = when {
        type == null -> "Tipo di chiave sconosciuto"
        type.startsWith("sk-") -> "Le chiavi FIDO/security key non sono supportate"
        type == "ssh-dss" -> "Le chiavi DSA sono insicure e non sono supportate"
        type == "ssh-rsa" && (public as? RSAPublicKey)?.modulus?.bitLength()?.let { it < MIN_RSA_BITS } == true ->
            "Chiave RSA troppo corta (minimo $MIN_RSA_BITS bit)"
        type !in SUPPORTED -> "Tipo di chiave non supportato: $type"
        else -> null
    }

    private val SUPPORTED = setOf(
        "ssh-ed25519", "ssh-rsa", "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521",
    )

    private fun fromKeyPair(kp: KeyPair, comment: String): SshKeyMaterial {
        val type = KeyType.fromKey(kp.public).toString()
        val algorithm = algorithmFor(type)
        // Re-encode via BC so PKCS#8 is consistent regardless of the parser that produced the key.
        val pkcs8 = KeyFactory.getInstance(algorithm, bc)
            .generatePrivate(PKCS8EncodedKeySpec(kp.private.encoded)).encoded
        val blob = Buffer.PlainBuffer().putPublicKey(kp.public).compactData
        return SshKeyMaterial(type, algorithm, pkcs8, blob, sanitizeComment(comment))
    }

    private class RecordingFinder(private val passphrase: CharArray?) : PasswordFinder {
        var asked = false
        override fun reqPassword(resource: Resource<*>?): CharArray? {
            asked = true
            return passphrase?.copyOf()
        }

        override fun shouldRetry(resource: Resource<*>?) = false
    }
}
