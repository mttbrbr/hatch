package app.hatch.core.model

/**
 * Parsed form of a quick-connect string such as `user@host`, `user@host:2222`,
 * `ssh://user@[fd7a::1]:22` or a bare host.
 */
data class SshTarget(val username: String?, val host: String, val port: Int)

object SshTargetParser {

    fun parse(input: String): Result<SshTarget> = runCatching {
        var s = input.trim()
        require(s.isNotEmpty()) { "Empty address" }
        require(s.none { it.isWhitespace() }) { "Address contains spaces" }

        if (s.startsWith("ssh://", ignoreCase = true)) s = s.substring(6).trimEnd('/')

        val at = s.lastIndexOf('@')
        val user = if (at >= 0) s.substring(0, at) else null
        if (user != null) require(user.isNotEmpty()) { "Empty username" }
        val hostPort = if (at >= 0) s.substring(at + 1) else s

        val host: String
        var port = Server.DEFAULT_PORT
        if (hostPort.startsWith("[")) {
            val end = hostPort.indexOf(']')
            require(end > 1) { "Unterminated IPv6 address" }
            host = hostPort.substring(1, end)
            val rest = hostPort.substring(end + 1)
            if (rest.isNotEmpty()) {
                require(rest.startsWith(":")) { "Unexpected text after IPv6 address" }
                port = parsePort(rest.substring(1))
            }
        } else if (hostPort.count { it == ':' } > 1) {
            // Bare IPv6 without brackets: no port possible.
            host = hostPort
        } else {
            val colon = hostPort.indexOf(':')
            if (colon >= 0) {
                host = hostPort.substring(0, colon)
                port = parsePort(hostPort.substring(colon + 1))
            } else {
                host = hostPort
            }
        }
        require(HostValidator.isValidHost(host)) { "Invalid host: $host" }
        SshTarget(user, host, port)
    }

    fun parsePort(text: String): Int {
        val p = text.toIntOrNull()
        require(p != null && p in 1..65535) { "Invalid port: $text" }
        return p
    }
}

object HostValidator {
    private val label = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    private val ipv6 = Regex("^[0-9A-Fa-f:.]+(%[A-Za-z0-9._-]+)?$")

    /** Accepts DNS names (incl. MagicDNS *.ts.net), IPv4 and IPv6 literals. */
    fun isValidHost(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (host.contains(':')) return ipv6.matches(host) && host.count { it == ':' } >= 2
        val labels = host.trimEnd('.').split('.')
        if (labels.all { it.toIntOrNull() != null }) {
            return labels.size == 4 && labels.all { it.toInt() in 0..255 && it.length <= 3 }
        }
        return labels.all { label.matches(it) }
    }

    fun isValidUsername(user: String): Boolean =
        user.isNotEmpty() && user.length <= 64 && user.none { it.isWhitespace() || it == '@' || it == ':' }
}
