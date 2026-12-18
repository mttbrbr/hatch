package app.hatch.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Ciphertext produced by [KeystoreVault]. Safe to store: useless without the Keystore key. */
class Sealed(val iv: ByteArray, val ciphertext: ByteArray)

/** The Keystore key behind a secret is gone (e.g. a new fingerprint was enrolled). */
class SecretInvalidatedException(cause: Throwable? = null) : Exception("Secret no longer usable", cause)

/**
 * Encrypts secrets (SSH private keys, saved passwords) with one AES-256-GCM key per secret,
 * generated inside the Android Keystore (StrongBox when available) and usable only right
 * after a strong biometric authentication. Key material never leaves secure hardware.
 *
 * Usage: obtain a [Cipher] from [encryptCipher]/[decryptCipher], authorize it with
 * BiometricPrompt (CryptoObject), then call [seal]/[open].
 *
 * [requireAuth] = false exists only for instrumented tests.
 */
class KeystoreVault(private val context: Context, private val requireAuth: Boolean = true) {

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    /** Creates a fresh key for [alias] (replacing any previous one) and returns an ENCRYPT cipher. */
    fun encryptCipher(alias: String): Cipher {
        delete(alias)
        val key = generateKey(alias)
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /** Returns a DECRYPT cipher for [sealed]; throws [SecretInvalidatedException] if the key is gone. */
    fun decryptCipher(alias: String, sealed: Sealed): Cipher {
        val key = keyStore.getKey(alias, null) as? SecretKey ?: throw SecretInvalidatedException()
        return try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed.iv))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            delete(alias)
            throw SecretInvalidatedException(e)
        }
    }

    /** [aad] binds the ciphertext to its record so blobs cannot be swapped between records. */
    fun seal(cipher: Cipher, plaintext: ByteArray, aad: String): Sealed {
        cipher.updateAAD(aad.toByteArray())
        return Sealed(cipher.iv, cipher.doFinal(plaintext))
    }

    /** Returns plaintext; the caller must wipe it. Throws if tampered with or AAD mismatches. */
    fun open(cipher: Cipher, sealed: Sealed, aad: String): ByteArray {
        cipher.updateAAD(aad.toByteArray())
        return cipher.doFinal(sealed.ciphertext)
    }

    fun delete(alias: String) {
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    fun aliases(prefix: String): List<String> = keyStore.aliases().toList().filter { it.startsWith(prefix) }

    private fun generateKey(alias: String): SecretKey {
        val strongBox = context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        return try {
            buildKey(alias, strongBox)
        } catch (e: StrongBoxUnavailableException) {
            buildKey(alias, false)
        }
    }

    private fun buildKey(alias: String, strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setIsStrongBoxBacked(strongBox)
            .apply {
                if (requireAuth) {
                    setUserAuthenticationRequired(true)
                    // Every single use needs a fresh strong-biometric auth (timeout 0 = per operation).
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    // Someone who learns the PIN cannot enroll their finger to unlock secrets.
                    setInvalidatedByBiometricEnrollment(true)
                    setUnlockedDeviceRequired(true)
                }
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128

        fun keyAlias(keyId: String) = "hatch.key.$keyId"
        fun passwordAlias(serverId: Long) = "hatch.pw.$serverId"
    }
}
