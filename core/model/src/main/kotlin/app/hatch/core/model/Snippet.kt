package app.hatch.core.model

/** A saved command. [serverId] null = available on every server. */
data class Snippet(
    val id: Long = 0,
    val serverId: Long?,
    val name: String,
    val command: String,
    /** Press Enter after sending; off lets the user review/edit before running. */
    val runImmediately: Boolean = true,
) {
    /** Bytes to type into the terminal: newlines become CR like real typing. */
    fun toInput(): ByteArray {
        val body = command.replace("\r\n", "\n").trimEnd('\n').replace('\n', '\r')
        return (if (runImmediately) "$body\r" else body).toByteArray(Charsets.UTF_8)
    }
}
