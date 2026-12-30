package app.hatch.feature.session

import android.os.Looper
import app.hatch.core.ui.HatchPalette
import app.hatch.core.ui.ThemeId
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TextStyle
import java.util.WeakHashMap

/** Maps the app theme onto Termux's color scheme. Main thread only, like the emulator. */
object TerminalTheme {
    private val applied = WeakHashMap<TerminalEmulator, ThemeId>()
    private var current: ThemeId? = null

    /** Sets the default colors used by emulators created from now on (and by RIS resets). */
    fun install(palette: HatchPalette) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (current == palette.id) return
        val colors = TerminalColors.COLOR_SCHEME.mDefaultColors
        for (i in 0 until 16) colors[i] = palette.terminal[i]
        colors[TextStyle.COLOR_INDEX_FOREGROUND] = palette.terminal[16]
        colors[TextStyle.COLOR_INDEX_BACKGROUND] = palette.terminal[17]
        colors[TextStyle.COLOR_INDEX_CURSOR] = palette.terminal[18]
        current = palette.id
    }

    /**
     * Brings an existing emulator to the current theme. Only resets when the theme differs,
     * so colors a remote program set with OSC 4 survive re-attaching the view.
     * Returns true if the colors changed.
     */
    fun refresh(emulator: TerminalEmulator?): Boolean {
        val theme = current ?: return false
        if (emulator == null || applied[emulator] == theme) return false
        applied[emulator] = theme
        emulator.mColors.reset()
        return true
    }
}
