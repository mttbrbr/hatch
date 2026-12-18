package app.hatch.core.model

/** Editable, unvalidated form of a [Server] as typed by the user. */
data class ServerDraft(
    val id: Long = 0,
    val name: String = "",
    val host: String = "",
    val port: String = Server.DEFAULT_PORT.toString(),
    val username: String = "",
    val authMethod: AuthMethod = AuthMethod.PASSWORD,
    val keyId: String? = null,
) {
    enum class Field { HOST, PORT, USERNAME, KEY }

    fun errors(): Map<Field, String> = buildMap {
        if (!HostValidator.isValidHost(host.trim())) put(Field.HOST, "Host non valido")
        val p = port.trim().toIntOrNull()
        if (p == null || p !in 1..65535) put(Field.PORT, "Porta tra 1 e 65535")
        if (!HostValidator.isValidUsername(username.trim())) put(Field.USERNAME, "Utente non valido")
        if (authMethod == AuthMethod.KEY && keyId == null) put(Field.KEY, "Scegli una chiave")
    }

    fun toServer(): Server? {
        if (errors().isNotEmpty()) return null
        return Server(
            id = id,
            name = name.trim(),
            host = host.trim(),
            port = port.trim().toInt(),
            username = username.trim(),
            authMethod = authMethod,
            keyId = if (authMethod == AuthMethod.KEY) keyId else null,
        )
    }

    /** Fills host/port/username from a pasted quick-connect string. */
    fun withTarget(target: SshTarget): ServerDraft = copy(
        host = target.host,
        port = target.port.toString(),
        username = target.username ?: username,
    )

    companion object {
        fun from(server: Server) = ServerDraft(
            id = server.id,
            name = server.name,
            host = server.host,
            port = server.port.toString(),
            username = server.username,
            authMethod = server.authMethod,
            keyId = server.keyId,
        )
    }
}
