package app.hatch.core.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
internal interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY sortOrder, name COLLATE NOCASE, host")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun get(id: Long): ServerEntity?

    @Upsert
    suspend fun upsert(server: ServerEntity): Long

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun delete(id: Long)
}
