package app.hatch.feature.session

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import java.lang.ref.WeakReference

/**
 * Receives emulator callbacks and forwards them to the attached [TerminalView], if any.
 * All log callbacks are dropped on purpose: terminal content must never reach logcat.
 */
class TerminalBridge : TerminalSessionClient {
    private var viewRef: WeakReference<TerminalView>? = null

    fun attach(view: TerminalView) {
        viewRef = WeakReference(view)
    }

    fun detach(view: TerminalView) {
        if (viewRef?.get() === view) viewRef = null
    }

    private val view get() = viewRef?.get()

    override fun onTextChanged(changedSession: TerminalSession) {
        view?.takeIf { it.currentSession === changedSession }?.onScreenUpdated()
    }

    override fun onTitleChanged(changedSession: TerminalSession) = Unit
    override fun onSessionFinished(finishedSession: TerminalSession) = Unit

    /** User-initiated copy from text selection. */
    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
        val v = view ?: return
        val cm = v.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Hatch", text ?: return)
        // Hide the content from clipboard previews/history (ClipDescription.EXTRA_IS_SENSITIVE).
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        cm.setPrimaryClip(clip)
    }

    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        val v = view ?: return
        val cm = v.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(v.context)?.toString() ?: return
        session?.emulator?.paste(text)
    }

    override fun onBell(session: TerminalSession) = Unit
    override fun onColorsChanged(session: TerminalSession) {
        view?.invalidate()
    }

    override fun onTerminalCursorStateChange(state: Boolean) = Unit
    override fun getTerminalCursorStyle(): Int? = null

    override fun logError(tag: String?, message: String?) = Unit
    override fun logWarn(tag: String?, message: String?) = Unit
    override fun logInfo(tag: String?, message: String?) = Unit
    override fun logDebug(tag: String?, message: String?) = Unit
    override fun logVerbose(tag: String?, message: String?) = Unit
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
    override fun logStackTrace(tag: String?, e: Exception?) = Unit
}
