package app.hatch.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SshTargetParserTest {

    private fun ok(s: String) = SshTargetParser.parse(s).getOrThrow()

    @Test fun userHost() = assertEquals(SshTarget("root", "example.com", 22), ok("root@example.com"))

    @Test fun userHostPort() = assertEquals(SshTarget("me", "10.0.0.5", 2222), ok("me@10.0.0.5:2222"))

    @Test fun bareHost() = assertEquals(SshTarget(null, "nas", 22), ok("nas"))

    @Test fun tailscaleIp() = assertEquals(SshTarget("pi", "100.101.102.103", 22), ok("pi@100.101.102.103"))

    @Test fun magicDns() =
        assertEquals(SshTarget("pi", "raspberry.tail1234.ts.net", 22), ok(" pi@raspberry.tail1234.ts.net "))

    @Test fun uri() = assertEquals(SshTarget("a", "h.io", 2200), ok("ssh://a@h.io:2200/"))

    @Test fun ipv6Bracketed() = assertEquals(SshTarget("u", "fd7a:115c:a1e0::1", 2222), ok("u@[fd7a:115c:a1e0::1]:2222"))

    @Test fun ipv6Bare() = assertEquals(SshTarget("u", "::1", 22), ok("u@::1"))

    @Test fun userWithAtSign() = assertEquals(SshTarget("a@corp", "h", 22), ok("a@corp@h"))

    @Test fun rejectsBadInput() {
        listOf("", "  ", "@host", "u@", "u@host:0", "u@host:70000", "u@host:abc", "u@ho st",
            "u@[::1", "u@[::1]x", "u@-bad-.com", "u@300.1.1.1", "u@host_name")
            .forEach { assertTrue(SshTargetParser.parse(it).isFailure, "should reject '$it'") }
    }

    @Test fun draftValidation() {
        val bad = ServerDraft(host = "", port = "0", username = "")
        assertEquals(setOf(ServerDraft.Field.HOST, ServerDraft.Field.PORT, ServerDraft.Field.USERNAME), bad.errors().keys)
        assertEquals(null, bad.toServer())

        val good = ServerDraft(name = " NAS ", host = " nas.ts.net ", port = "2222", username = "me")
        val s = good.toServer()!!
        assertEquals("NAS", s.name)
        assertEquals("nas.ts.net", s.host)
        assertEquals(2222, s.port)
    }

    @Test fun addressFormatting() {
        assertEquals("me@h", Server(name = "", host = "h", username = "me").displayName)
        assertEquals("me@[::1]:2222", Server(name = "", host = "::1", port = 2222, username = "me").address)
        assertFalse(HostValidator.isValidUsername("a b"))
    }
}
