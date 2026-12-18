package app.hatch.core.keys

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.Signature

class SshKeysTest {

    private fun res(name: String) = javaClass.getResource("/keys/$name")!!.readText()

    private val fingerprints: Map<String, String> = res("fingerprints.txt").lines().filter { it.isNotBlank() }
        .associate { it.substringBefore(".pub ") to it.substringAfter(" ") }

    private fun importOk(name: String, pass: String? = null): SshKeyMaterial {
        val r = SshKeys.import(res(name), pass?.toCharArray())
        assertInstanceOf(ImportResult.Success::class.java, r, "import $name: $r")
        return (r as ImportResult.Success).key
    }

    @Test fun importsOpenSshEd25519WithMatchingFingerprint() {
        val k = importOk("ed25519")
        assertEquals("ssh-ed25519", k.type)
        assertEquals(fingerprints["ed25519"], k.fingerprint)
        // Public line must equal what ssh-keygen wrote (minus comment).
        assertEquals(res("ed25519.pub").split(" ").take(2), k.publicLine.split(" ").take(2))
    }

    @Test fun importsRsaAndEcdsaAndPem() {
        assertEquals(fingerprints["rsa3072"], importOk("rsa3072").fingerprint)
        assertEquals(fingerprints["ecdsa256"], importOk("ecdsa256").fingerprint)
        assertEquals(fingerprints["rsa_pem"], importOk("rsa_pem").fingerprint)
    }

    @Test fun encryptedKeyFlow() {
        assertEquals(ImportResult.NeedsPassphrase, SshKeys.import(res("ed25519_enc"), null))
        assertEquals(ImportResult.WrongPassphrase, SshKeys.import(res("ed25519_enc"), "wrong".toCharArray()))
        assertEquals(fingerprints["ed25519_enc"], importOk("ed25519_enc", "correct horse").fingerprint)
    }

    @Test fun rejectsWeakAndInvalid() {
        assertInstanceOf(ImportResult.Rejected::class.java, SshKeys.import(res("rsa1024"), null))
        assertInstanceOf(ImportResult.Rejected::class.java, SshKeys.import("hello", null))
        assertInstanceOf(ImportResult.Rejected::class.java, SshKeys.import(res("ed25519.pub"), null))
        assertInstanceOf(
            ImportResult.Rejected::class.java,
            SshKeys.import("-----BEGIN OPENSSH PRIVATE KEY-----\nAAAA\n-----END OPENSSH PRIVATE KEY-----", null),
        )
    }

    @Test fun generatedKeySignsAndRoundTrips() {
        val k = SshKeys.generateEd25519("phone")
        assertEquals("ssh-ed25519", k.type)
        assertTrue(k.publicLine.matches(Regex("^ssh-ed25519 [A-Za-z0-9+/]+=* phone$")))
        val kp = SshKeys.toKeyPair(k)
        val data = "challenge".toByteArray()
        val sig = Signature.getInstance("Ed25519").run { initSign(kp.private); update(data); sign() }
        val ok = Signature.getInstance("Ed25519").run { initVerify(kp.public); update(data); verify(sig) }
        assertTrue(ok)
    }

    @Test fun keysAreUniqueAndWipeable() {
        val a = SshKeys.generateEd25519("")
        val b = SshKeys.generateEd25519("")
        assertFalse(a.publicBlob.contentEquals(b.publicBlob))
        a.wipe()
        assertTrue(a.privatePkcs8.all { it == 0.toByte() })
        assertFalse(a.toString().contains(a.privatePkcs8.joinToString()))
    }

    @Test fun commentCannotBreakShellQuoting() {
        val k = SshKeys.generateEd25519("x'; rm -rf ~; echo '\$(id)`whoami`")
        val comment = k.publicLine.split(" ").drop(2).joinToString(" ")
        assertTrue(comment.all { it.isLetterOrDigit() || it in "._@-" }, comment)
    }

    @Test fun keyPairFromStorageMatches() {
        val k = SshKeys.generateEd25519("a")
        val kp = SshKeys.keyPair(k.type, k.privatePkcs8.copyOf(), k.publicBlob)
        assertEquals(k.publicBlob.toList(), net.schmizz.sshj.common.Buffer.PlainBuffer().putPublicKey(kp.public).compactData.toList())
    }
}
