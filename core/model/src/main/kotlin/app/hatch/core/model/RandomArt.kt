package app.hatch.core.model

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * OpenSSH "drunken bishop" randomart, identical to `ssh-keygen -lv` output so the user can
 * compare the picture on the phone with the one on the server. Visualization only: the
 * security decision is still the exact fingerprint/blob comparison in [HostKeyPolicy].
 */
object RandomArt {
    const val WIDTH = 17
    const val HEIGHT = 9
    const val SYMBOLS = " .o+=*BOX@%&#/^SE"
    private const val LEN = SYMBOLS.length - 1 // 16, as in OpenSSH

    /** Symbol indices into [SYMBOLS], as rows [y][x]. 15 = start, 16 = end. */
    fun field(digest: ByteArray): Array<IntArray> {
        val f = Array(WIDTH) { IntArray(HEIGHT) }
        var x = WIDTH / 2
        var y = HEIGHT / 2
        for (byte in digest) {
            var input = byte.toInt() and 0xff
            repeat(4) {
                x += if (input and 0x1 != 0) 1 else -1
                y += if (input and 0x2 != 0) 1 else -1
                x = x.coerceIn(0, WIDTH - 1)
                y = y.coerceIn(0, HEIGHT - 1)
                if (f[x][y] < LEN - 2) f[x][y]++
                input = input shr 2
            }
        }
        f[WIDTH / 2][HEIGHT / 2] = LEN - 1
        f[x][y] = LEN
        return Array(HEIGHT) { row -> IntArray(WIDTH) { col -> f[col][row] } }
    }

    /** Field for the SHA-256 fingerprint of a wire-format public key [blob]. */
    fun forKey(blob: ByteArray): Array<IntArray> = field(MessageDigest.getInstance("SHA-256").digest(blob))

    /** Full box exactly as `ssh-keygen -lv` prints it (lines joined with '\n'). */
    fun render(blob: ByteArray): String {
        val rows = forKey(blob)
        val sb = StringBuilder()
        sb.append(border(title(blob))).append('\n')
        rows.forEach { r -> sb.append('|'); r.forEach { sb.append(SYMBOLS[it]) }; sb.append("|\n") }
        sb.append(border("[SHA256]"))
        return sb.toString()
    }

    /** "+--[ED25519 256]--+" style border with [label] centered as OpenSSH does. */
    fun border(label: String): String {
        val l = label.take(WIDTH - 1)
        val left = (WIDTH - l.length) / 2
        return "+" + "-".repeat(left) + l + "-".repeat(WIDTH - left - l.length) + "+"
    }

    /** "[TYPE BITS]" as OpenSSH's sshkey_type()/sshkey_size(); "[TYPE]" when too long. */
    fun title(blob: ByteArray): String {
        val (type, bits) = describe(blob)
        val full = if (bits > 0) "[$type $bits]" else "[$type]"
        return if (full.length > WIDTH) "[$type]" else full
    }

    /** OpenSSH display name and size of a key blob; size 0 when unknown. */
    fun describe(blob: ByteArray): Pair<String, Int> {
        val buf = ByteBuffer.wrap(blob)
        val name = runCatching { String(readString(buf), Charsets.US_ASCII) }.getOrDefault("")
        return when (name) {
            "ssh-ed25519" -> "ED25519" to 256
            "sk-ssh-ed25519@openssh.com" -> "ED25519-SK" to 256
            "ecdsa-sha2-nistp256" -> "ECDSA" to 256
            "ecdsa-sha2-nistp384" -> "ECDSA" to 384
            "ecdsa-sha2-nistp521" -> "ECDSA" to 521
            "sk-ecdsa-sha2-nistp256@openssh.com" -> "ECDSA-SK" to 256
            "ssh-rsa" -> "RSA" to runCatching {
                readString(buf) // e
                BigInteger(1, readString(buf)).bitLength()
            }.getOrDefault(0)
            else -> name.uppercase().ifEmpty { "UNKNOWN" } to 0
        }
    }

    private fun readString(buf: ByteBuffer): ByteArray {
        val len = buf.int
        require(len in 0..buf.remaining()) { "bad length" }
        return ByteArray(len).also { buf.get(it) }
    }
}
