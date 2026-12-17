package app.hatch.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.hatch.core.model.KnownHostKey

@Entity(tableName = "known_hosts", indices = [Index(value = ["host", "port", "keyType"], unique = true)])
internal class KnownHostEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val host: String,
    val port: Int,
    val keyType: String,
    val blob: ByteArray,
    val addedAt: Long,
) {
    fun toModel() = KnownHostKey(host, port, keyType, blob, addedAt)
}

@Dao
internal interface KnownHostDao {
    @Query("SELECT * FROM known_hosts WHERE host = :host AND port = :port")
    suspend fun find(host: String, port: Int): List<KnownHostEntity>

    @Upsert
    suspend fun upsert(entity: KnownHostEntity)

    @Query("DELETE FROM known_hosts WHERE host = :host AND port = :port")
    suspend fun forget(host: String, port: Int)
}
