package app.hatch.core.model

/** How Hatch authenticates against a server. */
enum class AuthMethod {
    /** Password, typed each time or stored encrypted. */
    PASSWORD,

    /** Private key held by Hatch (see [Server.keyId]). */
    KEY,

    /** "none" auth, e.g. Tailscale SSH where the tailnet identity is enough. */
    NONE,
}

data class Server(
    val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int = DEFAULT_PORT,
    val username: String,
    val authMethod: AuthMethod = AuthMethod.PASSWORD,
    /** Reference to a stored key when [authMethod] is [AuthMethod.KEY]. */
    val keyId: String? = null,
) {
    /** Name shown in lists; falls back to user@host. */
    val displayName: String get() = name.ifBlank { address }

    val address: String
        get() {
            val h = if (host.contains(':')) "[$host]" else host
            return if (port == DEFAULT_PORT) "$username@$h" else "$username@$h:$port"
        }

    companion object {
        const val DEFAULT_PORT = 22
    }
}
