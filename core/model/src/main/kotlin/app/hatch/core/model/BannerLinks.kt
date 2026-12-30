package app.hatch.core.model

import java.net.URI

/**
 * Finds the approval link in a server banner, e.g. Tailscale SSH check mode:
 * "# To authenticate, visit: https://login.tailscale.com/a/abc123".
 * Only plain https URLs with a host are returned; the user still opens them by hand.
 */
object BannerLinks {
    private val URL = Regex("""https://[^\s<>"'`\\\p{Cntrl}]+""")

    fun firstHttps(text: String): String? {
        for (m in URL.findAll(text)) {
            val candidate = m.value.trimEnd('.', ',', ';', ':', ')', ']', '!', '?')
            if (candidate.any { it.isISOControl() }) continue
            val uri = runCatching { URI(candidate) }.getOrNull() ?: continue
            if (uri.scheme == "https" && !uri.host.isNullOrEmpty() && uri.userInfo == null) return candidate
        }
        return null
    }

    /** Host shown prominently so the user sees where the link goes. */
    fun host(url: String): String = runCatching { URI(url).host }.getOrNull().orEmpty()
}
