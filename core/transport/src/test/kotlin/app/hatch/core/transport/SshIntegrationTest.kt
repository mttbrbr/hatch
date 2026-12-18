package app.hatch.core.transport

import app.hatch.core.keys.ImportResult
import app.hatch.core.keys.SshKeys
import app.hatch.core.model.KnownHostKey
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/** Runs against the Docker sshd from docker/; see README. */
@EnabledIfEnvironmentVariable(named = "HATCH_IT_HOST", matches = ".+")
class SshIntegrationTest {
    private val host = System.getenv("HATCH_IT_HOST")
    private val port = System.getenv("HATCH_IT_PORT")?.toInt() ?: 2222
    private val user = System.getenv("HATCH_IT_USER") ?: "hatch"
    private val password = System.getenv("HATCH_IT_PASSWORD") ?: "hatch"

    private fun trustedKey(): KnownHostKey = runBlocking {
        val r = SshConnector.connect(host, port, emptyList())
        assertInstanceOf(ConnectResult.HostKeyUnknown::class.java, r)
        (r as ConnectResult.HostKeyUnknown).presented.toKnown(0)
    }

    @Test fun firstConnectionIsUnknownThenTrusted(): Unit = runBlocking {
        val key = trustedKey()
        assertTrue(key.fingerprint.startsWith("SHA256:"))
        val r = SshConnector.connect(host, port, listOf(key))
        assertInstanceOf(ConnectResult.Connected::class.java, r)
        (r as ConnectResult.Connected).connection.close()
    }

    @Test fun changedKeyIsBlocked(): Unit = runBlocking {
        val key = trustedKey()
        val forged = key.copy(blob = key.blob.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() })
        val r = SshConnector.connect(host, port, listOf(forged))
        assertInstanceOf(ConnectResult.HostKeyChanged::class.java, r)
    }

    @Test fun wrongPasswordFailsAndIsWiped(): Unit = runBlocking {
        val conn = (SshConnector.connect(host, port, listOf(trustedKey())) as ConnectResult.Connected).connection
        val chars = "wrong-password".toCharArray()
        val e = assertThrows(TransportError::class.java) {
            runBlocking { conn.authenticate(user, Credentials.Password(chars)) }
        }
        assertEquals(TransportError.Kind.AUTH_FAILED, e.kind)
        assertTrue(chars.all { it == '\u0000' })
        conn.close()
    }

    @Test fun passwordLoginAndShellEcho(): Unit = runBlocking {
        val conn = (SshConnector.connect(host, port, listOf(trustedKey())) as ConnectResult.Connected).connection
        conn.authenticate(user, Credentials.Password(password.toCharArray()))
        val shell = conn.openShell("dumb", 80, 24)
        shell.write("echo hatch-\$((40+2))\n".toByteArray())
        val out = StringBuilder()
        val buf = ByteArray(4096)
        val deadline = System.currentTimeMillis() + 10_000
        while ("hatch-42" !in out && System.currentTimeMillis() < deadline) {
            val n = shell.input.read(buf)
            if (n < 0) break
            out.append(String(buf, 0, n))
        }
        assertTrue("hatch-42" in out, "output was: $out")
        shell.close()
        conn.close()
    }

    @Test fun unreachablePortReportsError(): Unit = runBlocking {
        val r = SshConnector.connect(host, 1, emptyList(), connectTimeoutMs = 3_000)
        assertInstanceOf(ConnectResult.Failed::class.java, r)
        assertEquals(TransportError.Kind.UNREACHABLE, (r as ConnectResult.Failed).error.kind)
    }

    @Test fun publicKeyLogin(): Unit = runBlocking {
        val path = System.getenv("HATCH_IT_KEY") ?: return@runBlocking
        val key = (SshKeys.import(java.io.File(path).readText(), null) as ImportResult.Success).key
        val conn = (SshConnector.connect(host, port, listOf(trustedKey())) as ConnectResult.Connected).connection
        conn.authenticate(user, Credentials.PublicKey(SshKeys.toKeyPair(key)))
        assertTrue(conn.isAuthenticated)
        key.wipe()
        conn.close()
    }

    @Test fun unauthorizedKeyIsRejected(): Unit = runBlocking {
        val key = SshKeys.generateEd25519("not-authorized")
        val conn = (SshConnector.connect(host, port, listOf(trustedKey())) as ConnectResult.Connected).connection
        val e = assertThrows(TransportError::class.java) {
            runBlocking { conn.authenticate(user, Credentials.PublicKey(SshKeys.toKeyPair(key))) }
        }
        assertEquals(TransportError.Kind.AUTH_FAILED, e.kind)
        conn.close()
    }

    @Test fun sftpRoundTrip(): Unit = runBlocking {
        val conn = (SshConnector.connect(host, port, listOf(trustedKey())) as ConnectResult.Connected).connection
        conn.authenticate(user, Credentials.Password(password.toCharArray()))
        conn.openFiles().use { files ->
            val home = files.home()
            val dir = RemotePaths.join(home, "hatch-it-${System.nanoTime()}")
            files.mkdir(dir)
            val f = RemotePaths.join(dir, "hello.txt")
            files.writeAll(f, "ciao è\n".toByteArray())
            assertEquals("ciao è\n", String(files.readAll(f, 1024)))
            assertThrows(TransportError::class.java) { runBlocking { files.readAll(f, 2) } }
            val big = ByteArray(300_000) { (it % 251).toByte() }
            val up = RemotePaths.join(dir, "big.bin")
            files.upload(big.inputStream(), up) {}
            val out = java.io.ByteArrayOutputStream()
            files.download(up, out) {}
            assertTrue(big.contentEquals(out.toByteArray()))
            val names = files.list(dir).map { it.name }
            assertEquals(listOf("big.bin", "hello.txt"), names)
            files.rename(f, RemotePaths.join(dir, "renamed.txt"))
            // Non-empty directory must NOT be deleted (no recursive deletes).
            assertThrows(TransportError::class.java) { runBlocking { files.delete(files.stat(dir)!!) } }
            files.list(dir).forEach { files.delete(it) }
            files.delete(files.stat(dir)!!)
            assertEquals(null, files.stat(dir))
        }
        conn.close()
    }
}
