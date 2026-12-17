package app.hatch.feature.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RawOutputTest {
    private fun render(s: String) = RawOutput().apply { s.toCharArray().let { append(it, it.size) } }.text

    @Test fun stripsColors() = assertEquals("red ok\n", render("\u001b[31mred\u001b[0m ok\r\n"))

    @Test fun stripsTitleOsc() = assertEquals("$ ", render("\u001b]0;user@host: ~\u0007$ "))

    @Test fun backspace() = assertEquals("ab", render("abc\b"))

    @Test fun capsLength() {
        val r = RawOutput(maxChars = 10)
        val c = "0123456789abcdef".toCharArray()
        r.append(c, c.size)
        assertEquals("6789abcdef", r.text)
    }
}
