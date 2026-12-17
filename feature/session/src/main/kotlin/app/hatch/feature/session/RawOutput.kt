package app.hatch.feature.session

/**
 * Minimal text cleanup for the stage-2 raw view: drops escape sequences,
 * handles CR/LF and backspace. Replaced by the real emulator in stage 3.
 */
class RawOutput(private val maxChars: Int = 100_000) {
    private val sb = StringBuilder()
    private var state = State.TEXT

    private enum class State { TEXT, ESC, CSI, OSC, OSC_ESC }

    val text: String get() = sb.toString()

    fun append(chars: CharArray, len: Int) {
        for (i in 0 until len) feed(chars[i])
        if (sb.length > maxChars) sb.delete(0, sb.length - maxChars)
    }

    private fun feed(c: Char) {
        when (state) {
            State.TEXT -> when (c) {
                '\u001b' -> state = State.ESC
                '\r', '\u0007' -> Unit
                '\b' -> if (sb.isNotEmpty() && sb.last() != '\n') sb.setLength(sb.length - 1)
                else -> if (c == '\n' || c == '\t' || c >= ' ') sb.append(c)
            }
            State.ESC -> state = when (c) {
                '[' -> State.CSI
                ']' -> State.OSC
                else -> State.TEXT
            }
            State.CSI -> if (c in '@'..'~') state = State.TEXT
            State.OSC -> when (c) {
                '\u0007' -> state = State.TEXT
                '\u001b' -> state = State.OSC_ESC
                else -> Unit
            }
            State.OSC_ESC -> state = State.TEXT
        }
    }
}
