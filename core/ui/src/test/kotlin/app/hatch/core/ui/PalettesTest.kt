package app.hatch.core.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class PalettesTest {

    private fun luminance(argb: Int): Double {
        fun ch(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * ch(argb shr 16 and 0xff) + 0.7152 * ch(argb shr 8 and 0xff) + 0.0722 * ch(argb and 0xff)
    }

    private fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    @Test
    fun `every theme has a full terminal palette on true black`() {
        ThemeId.entries.forEach { id ->
            val p = HatchPalette.of(id)
            assertEquals(19, p.terminal.size, "$id")
            assertEquals(0xFF000000.toInt(), p.terminal[17], "$id background")
        }
    }

    @Test
    fun `terminal text colors are readable on black`() {
        // ANSI 1-7 and 9-15 plus foreground and cursor: at least WCAG AA (4.5:1).
        ThemeId.entries.forEach { id ->
            val t = HatchPalette.of(id).terminal
            (listOf(1, 2, 3, 4, 5, 6, 7, 9, 10, 11, 12, 13, 14, 15, 16, 18)).forEach { i ->
                val c = contrast(t[i], 0xFF000000.toInt())
                assertTrue(c >= 4.5, "$id color $i contrast $c")
            }
            // Bright black is used for comments and autosuggestions.
            assertTrue(contrast(t[8], 0xFF000000.toInt()) >= 3.0, "$id bright black")
        }
    }

    @Test
    fun `stored names parse back and unknown falls back to default`() {
        ThemeId.entries.forEach { assertEquals(it, ThemeId.parse(it.name)) }
        assertEquals(ThemeId.DEFAULT, ThemeId.parse("NOPE"))
        assertEquals(ThemeId.DEFAULT, ThemeId.parse(null))
    }
}
