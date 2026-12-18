package app.hatch.feature.sftp

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TextDecodeTest {
    @Test fun utf8Text() = assertEquals("città\n", SftpViewModel.decodeUtf8Text("città\n".toByteArray()))
    @Test fun binaryWithNul() = assertNull(SftpViewModel.decodeUtf8Text(byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 0)))
    @Test fun invalidUtf8() = assertNull(SftpViewModel.decodeUtf8Text(byteArrayOf(0xC3.toByte(), 0x28)))
}
