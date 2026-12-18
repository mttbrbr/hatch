package app.hatch.core.data

import app.hatch.core.model.StoredKey
import app.hatch.core.model.StoredPassword
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Persists only ciphertext produced by the Keystore vault; never plaintext secrets. */
class SecretRepository internal constructor(private val dao: SecretDao) {

    val keys: Flow<List<StoredKey>> = dao.observeKeys().map { l -> l.map { it.toModel() } }

    suspend fun key(id: String): StoredKey? = dao.key(id)?.toModel()

    suspend fun saveKey(k: StoredKey) = dao.upsertKey(
        SshKeyEntity(k.id, k.name, k.type, k.publicBlob, k.comment, k.iv, k.ciphertext, k.createdAt)
    )

    suspend fun deleteKey(id: String) = dao.deleteKey(id)
    suspend fun keyIds(): List<String> = dao.keyIds()

    suspend fun password(serverId: Long): StoredPassword? =
        dao.password(serverId)?.let { StoredPassword(it.serverId, it.iv, it.ciphertext) }

    suspend fun savePassword(p: StoredPassword) = dao.upsertPassword(SavedPasswordEntity(p.serverId, p.iv, p.ciphertext))
    suspend fun deletePassword(serverId: Long) = dao.deletePassword(serverId)
    suspend fun passwordServerIds(): List<Long> = dao.passwordServerIds()
}
