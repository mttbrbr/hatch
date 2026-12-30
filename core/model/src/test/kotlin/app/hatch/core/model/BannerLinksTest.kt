package app.hatch.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BannerLinksTest {

    @Test
    fun `finds tailscale check link`() {
        val banner = "# Tailscale SSH requires an additional check.\n" +
            "# To authenticate, visit: https://login.tailscale.com/a/l1b2c3d4e5f6\n"
        assertEquals("https://login.tailscale.com/a/l1b2c3d4e5f6", BannerLinks.firstHttps(banner))
        assertEquals("login.tailscale.com", BannerLinks.host(BannerLinks.firstHttps(banner)!!))
    }

    @Test
    fun `strips trailing punctuation`() {
        assertEquals("https://hs.example.org/a/x", BannerLinks.firstHttps("visit https://hs.example.org/a/x."))
    }

    @Test
    fun `ignores non https and userinfo tricks`() {
        assertNull(BannerLinks.firstHttps("visit http://login.tailscale.com/a/x"))
        assertNull(BannerLinks.firstHttps("javascript:alert(1)"))
        assertNull(BannerLinks.firstHttps("https://login.tailscale.com@evil.example/a"))
        assertNull(BannerLinks.firstHttps("no links here"))
    }

    @Test
    fun `stops at whitespace and escape bytes`() {
        assertEquals("https://a.example/x", BannerLinks.firstHttps("https://a.example/x\u001b[0m rest"))
    }
}
