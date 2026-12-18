package app.hatch.feature.session

/**
 * Sticky modifier for the on-screen key bar: tap = applies to the next key only,
 * long press = locked until tapped again.
 */
class StickyModifier {
    enum class Mode { OFF, ONCE, LOCKED }

    var mode: Mode = Mode.OFF
        private set
    var onChange: (Mode) -> Unit = {}

    val isActive get() = mode != Mode.OFF

    fun tap() = set(if (mode == Mode.OFF) Mode.ONCE else Mode.OFF)

    fun lock() = set(if (mode == Mode.LOCKED) Mode.OFF else Mode.LOCKED)

    /** Reads the modifier for one key press; a one-shot modifier turns off. */
    fun consume(): Boolean {
        val active = isActive
        if (mode == Mode.ONCE) set(Mode.OFF)
        return active
    }

    private fun set(m: Mode) {
        mode = m
        onChange(m)
    }
}
