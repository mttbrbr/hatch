package app.hatch.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SnippetTest {
    private fun s(cmd: String, run: Boolean = true) = String(Snippet(0, null, "n", cmd, run).toInput())

    @Test fun runsWithEnter() = assertEquals("uptime\r", s("uptime"))
    @Test fun noEnterWhenReviewing() = assertEquals("sudo reboot", s("sudo reboot", run = false))
    @Test fun multilineUsesCr() = assertEquals("cd /srv\rls\r", s("cd /srv\r\nls\n"))
    @Test fun unicode() = assertEquals("echo è\r", s("echo è"))
}
