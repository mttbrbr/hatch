package app.hatch.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.hatch.core.model.StoredKey
import app.hatch.core.model.StoredPassword
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "ssh_keys")
internal class SshKeyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val publicBlob: ByteArray,
    val comment: String,
    val iv: ByteArray,
    val ciphertext: ByteArray,
    val createdAt: Long,
) {
    fun toModel() = StoredKey(id, name, type, publicBlob, comment, iv, ciphertext, createdAt)
}

@Entity(
    tableName = "saved_passwords",
    foreignKeys = [ForeignKey(ServerEntity::class, ["id"], ["serverId"], onDelete = ForeignKey.CASCADE)],
)
internal class SavedPasswordEntity(
    @PrimaryKey val serverId: Long,
    val iv: ByteArray,
    val ciphertext: ByteArray,
)

@Dao
internal interface SecretDao {
    @Query("SELECT * FROM ssh_keys ORDER BY createdAt")
    fun observeKeys(): Flow<List<SshKeyEntity>>

    @Query("SELECT * FROM ssh_keys WHERE id = :id")
    suspend fun key(id: String): SshKeyEntity?

    @Upsert
    suspend fun upsertKey(key: SshKeyEntity)

    @Query("DELETE FROM ssh_keys WHERE id = :id")
    suspend fun deleteKey(id: String)

    @Query("SELECT id FROM ssh_keys")
    suspend fun keyIds(): List<String>

    @Query("SELECT * FROM saved_passwords WHERE serverId = :serverId")
    suspend fun password(serverId: Long): SavedPasswordEntity?

    @Upsert
    suspend fun upsertPassword(p: SavedPasswordEntity)

    @Query("DELETE FROM saved_passwords WHERE serverId = :serverId")
    suspend fun deletePassword(serverId: Long)

    @Query("SELECT serverId FROM saved_passwords")
    suspend fun passwordServerIds(): List<Long>
}
