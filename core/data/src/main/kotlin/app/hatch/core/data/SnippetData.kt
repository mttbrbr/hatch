package app.hatch.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.hatch.core.model.Snippet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(
    tableName = "snippets",
    foreignKeys = [ForeignKey(ServerEntity::class, ["id"], ["serverId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("serverId")],
)
internal data class SnippetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serverId: Long?,
    val name: String,
    val command: String,
    val runImmediately: Boolean,
) {
    fun toModel() = Snippet(id, serverId, name, command, runImmediately)
}

@Dao
internal interface SnippetDao {
    @Query("SELECT * FROM snippets WHERE serverId = :serverId OR serverId IS NULL ORDER BY serverId IS NULL, name COLLATE NOCASE")
    fun forServer(serverId: Long): Flow<List<SnippetEntity>>

    @Upsert
    suspend fun upsert(s: SnippetEntity)

    @Query("DELETE FROM snippets WHERE id = :id")
    suspend fun delete(id: Long)
}

class SnippetRepository internal constructor(private val dao: SnippetDao) {
    /** Server-specific snippets first, then global ones. */
    fun forServer(serverId: Long): Flow<List<Snippet>> = dao.forServer(serverId).map { l -> l.map { it.toModel() } }

    suspend fun save(s: Snippet) = dao.upsert(SnippetEntity(s.id, s.serverId, s.name.trim(), s.command, s.runImmediately))
    suspend fun delete(id: Long) = dao.delete(id)
}
