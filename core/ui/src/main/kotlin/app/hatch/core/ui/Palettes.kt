package app.hatch.core.ui

import androidx.compose.ui.graphics.Color

/** User-selectable look. Stored by [name] in preferences: never rename entries. */
enum class ThemeId(val label: String, val tagline: String) {
    PHOSPHOR("Phosphor", "Phosphor green, cyan and amber. Readable for hours."),
    ICE("Ice", "Electric cyan and lilac. Clean and technical."),
    SYNTHWAVE("Synthwave", "80s magenta and cyan. Lots of character."),
    AMBER("Amber CRT", "Amber monitor. Warm and restful at night."),
    ;

    companion object {
        val DEFAULT = PHOSPHOR
        fun parse(name: String?) = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * Colors of one theme. Surfaces are shared: true black for AMOLED, hairline outlines
 * instead of shadows. Only accents change between themes.
 */
data class HatchPalette(
    val id: ThemeId,
    /** Main neon: active state, primary actions, user@host. */
    val accent: Color,
    /** Paths, directories, links. */
    val secondary: Color,
    val warning: Color,
    val danger: Color,
    /** Terminal: ANSI 0–15 then foreground, background, cursor (ARGB). */
    val terminal: IntArray,
) {
    val onAccent = Color.Black
    val background = Color.Black
    val surface = Color(0xFF07080A)
    val surfaceHigh = Color(0xFF0D0F12)
    val surfaceHighest = Color(0xFF15171A)
    val hairline = Color(0xFF1E2126)
    val outline = Color(0xFF2A2E34)
    val text = Color(0xFFE8EAED)
    val textMuted = Color(0xFFA8ADB5)
    /** Lowest-contrast text still above 4.5:1 on black. */
    val textFaint = Color(0xFF8A8F98)

    fun glow(alpha: Float = 0.45f) = accent.copy(alpha = alpha)
    val accentLine get() = accent.copy(alpha = 0.35f)

    override fun equals(other: Any?) = other is HatchPalette && other.id == id
    override fun hashCode() = id.hashCode()

    companion object {
        fun of(id: ThemeId): HatchPalette = when (id) {
            ThemeId.PHOSPHOR -> PHOSPHOR
            ThemeId.ICE -> ICE
            ThemeId.SYNTHWAVE -> SYNTHWAVE
            ThemeId.AMBER -> AMBER
        }


        private fun ansi(vararg c: Long) = IntArray(c.size) { c[it].toInt() }

        private val PHOSPHOR = HatchPalette(
            ThemeId.PHOSPHOR,
            accent = Color(0xFF39FF88), secondary = Color(0xFF00E5FF),
            warning = Color(0xFFFFB000), danger = Color(0xFFFF4D6A),
            terminal = ansi(
                0xFF1A1D21, 0xFFFF4D6A, 0xFF39FF88, 0xFFFFB000, 0xFF4DA3FF, 0xFFD16BFF, 0xFF00E5FF, 0xFFC4C8CE,
                0xFF6B7079, 0xFFFF7A8F, 0xFF8CFFB8, 0xFFFFD166, 0xFF85C1FF, 0xFFE39BFF, 0xFF7AF0FF, 0xFFFFFFFF,
                0xFFE3E8E5, 0xFF000000, 0xFF39FF88,
            ),
        )

        private val ICE = HatchPalette(
            ThemeId.ICE,
            accent = Color(0xFF00E5FF), secondary = Color(0xFFB388FF),
            warning = Color(0xFFFFC857), danger = Color(0xFFFF5C8A),
            terminal = ansi(
                0xFF1A1D24, 0xFFFF5C8A, 0xFF5CFFB0, 0xFFFFC857, 0xFF5C9DFF, 0xFFB388FF, 0xFF00E5FF, 0xFFC4CCD6,
                0xFF6B7380, 0xFFFF8AAB, 0xFF94FFCC, 0xFFFFDA8A, 0xFF8FBCFF, 0xFFD0B5FF, 0xFF80F2FF, 0xFFFFFFFF,
                0xFFE4EEF5, 0xFF000000, 0xFF00E5FF,
            ),
        )

        private val SYNTHWAVE = HatchPalette(
            ThemeId.SYNTHWAVE,
            accent = Color(0xFFFF2BD6), secondary = Color(0xFF00E5FF),
            warning = Color(0xFFFFE14D), danger = Color(0xFFFF4D4D),
            terminal = ansi(
                0xFF1E1A24, 0xFFFF3864, 0xFF72F1B8, 0xFFFEDE5D, 0xFF6E7BFF, 0xFFFF2BD6, 0xFF00E5FF, 0xFFD7CCE6,
                0xFF736A80, 0xFFFF6F8F, 0xFFA3F7D2, 0xFFFFEA8F, 0xFF9AA3FF, 0xFFFF7AE6, 0xFF7AF0FF, 0xFFFFFFFF,
                0xFFF2E9FF, 0xFF000000, 0xFFFF2BD6,
            ),
        )

        private val AMBER = HatchPalette(
            ThemeId.AMBER,
            accent = Color(0xFFFFB000), secondary = Color(0xFFFF8A5C),
            warning = Color(0xFFFFE14D), danger = Color(0xFFFF5C5C),
            terminal = ansi(
                0xFF211C14, 0xFFFF5C3D, 0xFFC8E063, 0xFFFFB000, 0xFF7FA6D9, 0xFFE08FB0, 0xFF8FD9C8, 0xFFE6D2B0,
                0xFF7A6D58, 0xFFFF8566, 0xFFDDF08F, 0xFFFFCB4D, 0xFFA6C3E6, 0xFFF0B3CB, 0xFFB3EBDF, 0xFFFFF3DE,
                0xFFFFC966, 0xFF000000, 0xFFFFB000,
            ),
        )
    }
}
