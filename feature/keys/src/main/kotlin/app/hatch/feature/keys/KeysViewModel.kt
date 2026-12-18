package app.hatch.feature.keys

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hatch.core.data.SecretRepository
import app.hatch.core.data.ServerRepository
import app.hatch.core.keys.ImportResult
import app.hatch.core.keys.SshKeyMaterial
import app.hatch.core.keys.SshKeys
import app.hatch.core.model.AuthMethod
import app.hatch.core.model.StoredKey
import app.hatch.core.security.Authorizer
import app.hatch.core.security.BiometricResult
import app.hatch.core.security.KeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class KeysViewModel(
    private val secrets: SecretRepository,
    private val servers: ServerRepository,
    private val vault: KeystoreVault,
) : ViewModel() {

    val keys: StateFlow<List<StoredKey>?> = secrets.keys
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** One-shot message for a snackbar. */
    val message = MutableStateFlow<String?>(null)

    sealed interface ImportUi {
        data object Idle : ImportUi
        data object NeedsPassphrase : ImportUi
        data object WrongPassphrase : ImportUi
        data class Error(val text: String) : ImportUi
        data object Done : ImportUi
    }

    val importUi = MutableStateFlow<ImportUi>(ImportUi.Idle)

    fun generate(name: String, comment: String, auth: Authorizer) = viewModelScope.launch {
        val material = withContext(Dispatchers.Default) { SshKeys.generateEd25519(comment) }
        store(material, name, auth, "Chiave generata")
    }

    fun import(name: String, text: String, passphrase: CharArray?, auth: Authorizer) = viewModelScope.launch {
        val r = withContext(Dispatchers.Default) { SshKeys.import(text, passphrase, comment = name) }
        passphrase?.fill('\u0000')
        when (r) {
            ImportResult.NeedsPassphrase -> importUi.value = ImportUi.NeedsPassphrase
            ImportResult.WrongPassphrase -> importUi.value = ImportUi.WrongPassphrase
            is ImportResult.Rejected -> importUi.value = ImportUi.Error(r.reason)
            is ImportResult.Success -> {
                if (store(r.key, name, auth, "Chiave importata")) importUi.value = ImportUi.Done
            }
        }
    }

    fun resetImport() {
        importUi.value = ImportUi.Idle
    }

    /** Seals [material] with a fresh biometric-bound Keystore key, then wipes it. */
    private suspend fun store(material: SshKeyMaterial, name: String, auth: Authorizer, done: String): Boolean {
        val id = UUID.randomUUID().toString()
        val alias = KeystoreVault.keyAlias(id)
        try {
            val cipher = runCatching { vault.encryptCipher(alias) }.getOrElse {
                message.value = "Impossibile creare la chiave sicura: configura un'impronta digitale"
                return false
            }
            when (val r = auth.authorize("Proteggi la chiave", "Conferma con l'impronta per salvare \"$name\"", cipher)) {
                is BiometricResult.Success -> {
                    val sealed = vault.seal(r.cipher, material.privatePkcs8, StoredKey.aadFor(id))
                    secrets.saveKey(
                        StoredKey(
                            id = id, name = name, type = material.type, publicBlob = material.publicBlob,
                            comment = material.comment, iv = sealed.iv, ciphertext = sealed.ciphertext,
                            createdAt = System.currentTimeMillis(),
                        )
                    )
                    message.value = done
                    return true
                }
                BiometricResult.Cancelled -> vault.delete(alias)
                is BiometricResult.Error -> {
                    vault.delete(alias)
                    message.value = r.message
                }
            }
            return false
        } finally {
            material.wipe()
        }
    }

    /** Names of servers that use [keyId], to warn before deleting. */
    suspend fun serversUsing(keyId: String): List<String> =
        servers.servers.first().filter { it.authMethod == AuthMethod.KEY && it.keyId == keyId }.map { it.displayName }

    fun delete(key: StoredKey) = viewModelScope.launch {
        secrets.deleteKey(key.id)
        vault.delete(KeystoreVault.keyAlias(key.id))
        message.value = "Chiave eliminata"
    }
}
