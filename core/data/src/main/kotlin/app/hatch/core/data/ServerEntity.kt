package app.hatch.core.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import app.hatch.core.model.AuthMethod
import app.hatch.core.model.Server

@Entity(tableName = "servers")
internal data class ServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    /** Stored as enum name; unknown values fall back to PASSWORD. */
    val authMethod: String,
    val keyId: String?,
    val sortOrder: Int = 0,
) {
    fun toModel() = Server(
        id = id,
        name = name,
        host = host,
        port = port,
        username = username,
        authMethod = AuthMethod.entries.firstOrNull { it.name == authMethod } ?: AuthMethod.PASSWORD,
        keyId = keyId,
    )

    companion object {
        fun from(s: Server) = ServerEntity(
            id = s.id,
            name = s.name,
            host = s.host,
            port = s.port,
            username = s.username,
            authMethod = s.authMethod.name,
            keyId = s.keyId,
        )
    }
}
