package app.hatch.core.data

import app.hatch.core.model.Server
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ServerRepository internal constructor(private val dao: ServerDao) {

    val servers: Flow<List<Server>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun get(id: Long): Server? = dao.get(id)?.toModel()

    /** Inserts or updates; returns the server id. */
    suspend fun save(server: Server): Long {
        val rowId = dao.upsert(ServerEntity.from(server))
        return if (server.id != 0L) server.id else rowId
    }

    suspend fun delete(id: Long) = dao.delete(id)
}
