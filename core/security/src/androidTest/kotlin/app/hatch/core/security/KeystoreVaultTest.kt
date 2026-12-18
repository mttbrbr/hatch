package app.hatch.core.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import javax.crypto.AEADBadTagException

/** Runs on device. Uses requireAuth=false: biometric binding itself is enforced by Keystore. */
@RunWith(AndroidJUnit4::class)
class KeystoreVaultTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val vault = KeystoreVault(ctx, requireAuth = false)
    private val alias = "hatch.test.vault"

    @After fun cleanup() = vault.delete(alias)

    @Test fun roundTrip() {
        val secret = "private key bytes".toByteArray()
        val sealed = vault.seal(vault.encryptCipher(alias), secret, "key:1")
        assertFalse(sealed.ciphertext.contentEquals(secret))
        assertArrayEquals(secret, vault.open(vault.decryptCipher(alias, sealed), sealed, "key:1"))
    }

    @Test fun tamperingIsDetected() {
        val sealed = vault.seal(vault.encryptCipher(alias), "secret".toByteArray(), "key:1")
        sealed.ciphertext[0] = (sealed.ciphertext[0] + 1).toByte()
        assertThrows(AEADBadTagException::class.java) { vault.open(vault.decryptCipher(alias, sealed), sealed, "key:1") }
    }

    @Test fun ciphertextIsBoundToRecord() {
        val sealed = vault.seal(vault.encryptCipher(alias), "secret".toByteArray(), "key:1")
        assertThrows(AEADBadTagException::class.java) { vault.open(vault.decryptCipher(alias, sealed), sealed, "key:2") }
    }

    @Test fun freshIvEachTime() {
        val a = vault.seal(vault.encryptCipher(alias), "x".toByteArray(), "a")
        val b = vault.seal(vault.encryptCipher(alias), "x".toByteArray(), "a")
        assertNotEquals(a.iv.toList(), b.iv.toList())
    }

    @Test fun deletedKeyCannotDecrypt() {
        val sealed = vault.seal(vault.encryptCipher(alias), "secret".toByteArray(), "k")
        vault.delete(alias)
        assertThrows(SecretInvalidatedException::class.java) { vault.decryptCipher(alias, sealed) }
    }

    @Test fun keyIsHardwareBackedAndNotExportable() {
        vault.encryptCipher(alias)
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = ks.getKey(alias, null)
        // Keystore keys never expose raw bytes.
        assertTrue(key.encoded == null)
        val info = javax.crypto.SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            .getKeySpec(key as javax.crypto.SecretKey, android.security.keystore.KeyInfo::class.java) as android.security.keystore.KeyInfo
        assertTrue(info.securityLevel >= android.security.keystore.KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT)
    }

    /** The real configuration: without a biometric auth the key refuses to encrypt or decrypt. */
    @Test fun authBoundKeyIsUnusableWithoutBiometric() {
        val strict = KeystoreVault(ctx, requireAuth = true)
        val strictAlias = "hatch.test.strict"
        try {
            val cipher = strict.encryptCipher(strictAlias)
            val e = runCatching { strict.seal(cipher, "secret".toByteArray(), "k") }.exceptionOrNull()
            assertTrue("seal must fail without auth, got $e", e != null)
        } catch (e: IllegalStateException) {
            // No biometric enrolled: Keystore refuses to even create the key. Also safe.
        } finally {
            strict.delete(strictAlias)
        }
    }
}
