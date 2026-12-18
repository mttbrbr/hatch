package app.hatch.feature.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StickyModifierTest {
    @Test fun tapAppliesToNextKeyOnly() {
        val m = StickyModifier()
        m.tap()
        assertTrue(m.consume())   // Ctrl then C = Ctrl+C
        assertFalse(m.consume())  // next key is plain
    }

    @Test fun tapTwiceCancels() {
        val m = StickyModifier()
        m.tap(); m.tap()
        assertFalse(m.consume())
    }

    @Test fun lockPersistsUntilTapped() {
        val m = StickyModifier()
        m.lock()
        repeat(3) { assertTrue(m.consume()) }
        m.tap()
        assertEquals(StickyModifier.Mode.OFF, m.mode)
        assertFalse(m.consume())
    }

    @Test fun notifiesChanges() {
        val seen = mutableListOf<StickyModifier.Mode>()
        val m = StickyModifier().apply { onChange = { seen += it } }
        m.tap(); m.consume(); m.lock(); m.lock()
        assertEquals(listOf(StickyModifier.Mode.ONCE, StickyModifier.Mode.OFF, StickyModifier.Mode.LOCKED, StickyModifier.Mode.OFF), seen)
    }
}
