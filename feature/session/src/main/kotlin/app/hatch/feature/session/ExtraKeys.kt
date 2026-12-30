package app.hatch.feature.session

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.drawBehind
import app.hatch.core.ui.Hatch
import app.hatch.core.ui.HatchFonts
import app.hatch.core.ui.neonGlow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.terminal.KeyHandler
import com.termux.view.TerminalView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared between the terminal view client (soft keyboard) and the key bar. */
class TerminalKeys {
    val ctrl = StickyModifier()
    val alt = StickyModifier()
    var view: TerminalView? = null

    fun sendKeyCode(keyCode: Int) {
        val v = view ?: return
        var mods = 0
        if (ctrl.consume()) mods = mods or KeyHandler.KEYMOD_CTRL
        if (alt.consume()) mods = mods or KeyHandler.KEYMOD_ALT
        v.handleKeyCode(keyCode, mods)
    }

    fun sendChar(c: Char) {
        view?.inputCodePoint(c.code, ctrl.consume(), alt.consume())
    }
}

private sealed interface BarKey {
    val label: String

    data class Code(override val label: String, val keyCode: Int, val repeat: Boolean = false) : BarKey
    data class Chr(override val label: String, val c: Char) : BarKey
    data class Mod(override val label: String, val which: (TerminalKeys) -> StickyModifier) : BarKey
}

private val ROWS = listOf(
    listOf(
        BarKey.Code("ESC", KeyEvent.KEYCODE_ESCAPE),
        BarKey.Chr("|", '|'), BarKey.Chr("~", '~'), BarKey.Chr("/", '/'), BarKey.Chr("-", '-'),
        BarKey.Code("HOME", KeyEvent.KEYCODE_MOVE_HOME),
        BarKey.Code("↑", KeyEvent.KEYCODE_DPAD_UP, repeat = true),
        BarKey.Code("END", KeyEvent.KEYCODE_MOVE_END),
    ),
    listOf(
        BarKey.Code("TAB", KeyEvent.KEYCODE_TAB),
        BarKey.Mod("CTRL") { it.ctrl }, BarKey.Mod("ALT") { it.alt },
        BarKey.Code("PGUP", KeyEvent.KEYCODE_PAGE_UP), BarKey.Code("PGDN", KeyEvent.KEYCODE_PAGE_DOWN),
        BarKey.Code("←", KeyEvent.KEYCODE_DPAD_LEFT, repeat = true),
        BarKey.Code("↓", KeyEvent.KEYCODE_DPAD_DOWN, repeat = true),
        BarKey.Code("→", KeyEvent.KEYCODE_DPAD_RIGHT, repeat = true),
    ),
)

@Composable
fun ExtraKeysBar(keys: TerminalKeys, modifier: Modifier = Modifier) {
    // Mirror modifier modes into Compose state for highlighting.
    var ctrlMode by remember { mutableStateOf(keys.ctrl.mode) }
    var altMode by remember { mutableStateOf(keys.alt.mode) }
    keys.ctrl.onChange = { ctrlMode = it }
    keys.alt.onChange = { altMode = it }

    val p = Hatch.palette
    Column(
        modifier
            .fillMaxWidth()
            .background(p.surface)
            .drawBehind { drawLine(p.hairline, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, 0f), 1.dp.toPx()) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ROWS.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { key ->
                    val mode = when (key) {
                        is BarKey.Mod -> if (key.label == "CTRL") ctrlMode else altMode
                        else -> StickyModifier.Mode.OFF
                    }
                    KeyButton(
                        key = key,
                        mode = mode,
                        modifier = Modifier.weight(1f),
                        onPress = {
                            when (key) {
                                is BarKey.Code -> keys.sendKeyCode(key.keyCode)
                                is BarKey.Chr -> keys.sendChar(key.c)
                                is BarKey.Mod -> key.which(keys).tap()
                            }
                        },
                        onLongPress = { if (key is BarKey.Mod) key.which(keys).lock() },
                    )
                }
            }
        }
    }
}

/** Tap = [onPress]; hold on arrows = auto-repeat; hold on modifiers = [onLongPress] (lock). */
@Composable
private fun KeyButton(
    key: BarKey,
    mode: StickyModifier.Mode,
    modifier: Modifier,
    onPress: () -> Unit,
    onLongPress: () -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val p = Hatch.palette
    val shape = RoundedCornerShape(8.dp)
    val locked = mode == StickyModifier.Mode.LOCKED
    val once = mode == StickyModifier.Mode.ONCE
    val bg = when {
        locked -> p.accent
        pressed -> p.surfaceHighest
        else -> Color.Transparent
    }
    val fg = when {
        locked -> p.onAccent
        once -> p.accent
        else -> Color(0xFFD5D8DC)
    }
    val line = if (once || locked) p.accent else p.hairline
    val glow = if (once || locked) Modifier.neonGlow(p.glow(0.5f), 8.dp, 8.dp, stroke = once) else Modifier
    val repeats = key is BarKey.Code && key.repeat
    Box(
        modifier
            .height(40.dp)
            .then(glow)
            .background(bg, shape)
            .border(1.dp, line, shape)
            .pointerInput(key) {
                awaitEachGesture {
                    awaitFirstDown()
                    pressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    var longFired = false
                    val longJob = scope.launch {
                        delay(LONG_PRESS_MS)
                        longFired = true
                        if (repeats) {
                            while (true) { onPress(); delay(REPEAT_MS) }
                        } else {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            onLongPress()
                        }
                    }
                    waitForUpOrCancellation()
                    longJob.cancel()
                    pressed = false
                    if (!longFired) onPress()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            key.label,
            color = fg,
            fontFamily = HatchFonts.mono,
            fontWeight = if (key is BarKey.Mod) FontWeight.Bold else FontWeight.Medium,
            fontSize = if (key.label.length > 2) 11.sp else 15.sp,
            maxLines = 1,
        )
    }
}

private const val LONG_PRESS_MS = 400L
private const val REPEAT_MS = 60L
