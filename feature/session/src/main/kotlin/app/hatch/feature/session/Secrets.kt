package app.hatch.feature.session

import java.nio.ByteBuffer
import java.nio.CharBuffer

/** UTF-8 conversions that never create a String, so buffers can be wiped. */
internal object Secrets {
    fun charsToUtf8(chars: CharArray): ByteArray {
        val bb = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chars))
        val out = ByteArray(bb.remaining()).also { bb.get(it) }
        if (bb.hasArray()) bb.array().fill(0)
        return out
    }

    fun utf8ToChars(bytes: ByteArray): CharArray {
        val cb = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
        val out = CharArray(cb.remaining()).also { cb.get(it) }
        if (cb.hasArray()) cb.array().fill('\u0000')
        return out
    }
}
