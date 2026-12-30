package app.hatch.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.junit.jupiter.api.Test
import java.util.Base64

/** Vectors in resources/randomart were produced by `ssh-keygen -lvf k_<name>.pub` (OpenSSH). */
class RandomArtTest {

    private fun blob(name: String): ByteArray {
        val line = resource("k_$name.pub").trim()
        return Base64.getDecoder().decode(line.split(' ')[1])
    }

    private fun resource(path: String) =
        javaClass.getResource("/randomart/$path")!!.readText()

    @ParameterizedTest
    @ValueSource(strings = ["ed25519", "ecdsa256", "ecdsa384", "ecdsa521", "rsa2048", "rsa3072"])
    fun `matches ssh-keygen output`(name: String) {
        assertEquals(resource("k_$name.art").trimEnd('\n'), RandomArt.render(blob(name)))
    }

    @Test
    fun `describes key types and sizes`() {
        assertEquals("ED25519" to 256, RandomArt.describe(blob("ed25519")))
        assertEquals("RSA" to 3072, RandomArt.describe(blob("rsa3072")))
        assertEquals("ECDSA" to 384, RandomArt.describe(blob("ecdsa384")))
    }

    @Test
    fun `one bit of difference changes the picture`() {
        val b = blob("ed25519")
        val c = b.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertNotEquals(RandomArt.render(b), RandomArt.render(c))
    }

    @Test
    fun `garbage blob does not throw`() {
        val art = RandomArt.render(byteArrayOf(0, 0, 0, 99, 1, 2))
        assertEquals(RandomArt.HEIGHT + 2, art.lines().size)
    }
}
