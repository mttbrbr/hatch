package app.hatch.feature.session

import android.content.Context
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import app.hatch.core.ui.Hatch
import app.hatch.core.ui.R as UiR
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/** Hosts Termux's TerminalView and keeps it attached to the controller's current emulator. */
@Composable
fun TerminalPane(controller: SessionController, keys: TerminalKeys, modifier: Modifier = Modifier) {
    val terminal by controller.terminal.collectAsStateWithLifecycle()
    val holder = remember { arrayOfNulls<TerminalView>(1) }
    // Read here so a theme change recomposes and re-colors the emulator.
    val palette = Hatch.palette

    DisposableEffect(controller) {
        onDispose { holder[0]?.let(controller.bridge::detach) }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TerminalView(ctx, null).apply {
                holder[0] = this
                val client = ViewClient(this, keys)
                keys.view = this
                setTerminalViewClient(client)
                setTextSize(client.textSizePx) // creates the renderer: must come before setTypeface
                // Bundled font, no ligatures: one glyph per cell.
                ResourcesCompat.getFont(ctx, UiR.font.jetbrains_mono_regular)?.let(::setTypeface)
                isFocusable = true
                isFocusableInTouchMode = true
                keepScreenOn = true
                controller.bridge.attach(this)
                requestFocus()
            }
        },
        update = { view ->
            controller.bridge.attach(view)
            if (view.currentSession !== terminal) view.attachSession(terminal)
            TerminalTheme.install(palette)
            if (TerminalTheme.refresh(terminal.emulator)) view.invalidate()
        },
    )
}

private class ViewClient(private val view: TerminalView, private val keys: TerminalKeys) : TerminalViewClient {
    private val density = view.resources.displayMetrics
    private var textSizeSp = DEFAULT_SP
    val textSizePx: Int get() = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSizeSp, density).toInt()

    /** Pinch to zoom: step the font size, reset accumulated scale after each step. */
    override fun onScale(scale: Float): Float {
        if (scale < 0.9f || scale > 1.1f) {
            textSizeSp = (textSizeSp + if (scale > 1f) 1f else -1f).coerceIn(MIN_SP, MAX_SP)
            view.setTextSize(textSizePx)
            return 1f
        }
        return scale
    }

    override fun onSingleTapUp(e: MotionEvent) {
        view.requestFocus()
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(view, 0)
    }

    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = false
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) = Unit
    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession) = false
    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
    override fun onLongPress(event: MotionEvent) = false
    // Soft-keyboard input picks up the sticky CTRL/ALT from the key bar.
    override fun readControlKey() = keys.ctrl.consume()
    override fun readAltKey() = keys.alt.consume()
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession) = false
    override fun onEmulatorSet() = Unit

    override fun logError(tag: String?, message: String?) = Unit
    override fun logWarn(tag: String?, message: String?) = Unit
    override fun logInfo(tag: String?, message: String?) = Unit
    override fun logDebug(tag: String?, message: String?) = Unit
    override fun logVerbose(tag: String?, message: String?) = Unit
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
    override fun logStackTrace(tag: String?, e: Exception?) = Unit

    companion object {
        const val DEFAULT_SP = 12f
        const val MIN_SP = 7f
        const val MAX_SP = 28f
    }
}
