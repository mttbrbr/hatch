package app.hatch.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import java.util.Base64

class HostKeyPolicyTest {

    // Generated with ssh-keygen; fingerprint as printed by `ssh-keygen -lf`.
    private val blob = Base64.getDecoder().decode("AAAAC3NzaC1lZDI1NTE5AAAAIKa3pft3YUyrJK8BdPeV6pA2TrWBZ8VQljv7rkFi5OK8")
    private val other = blob.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() }

    private fun presented(b: ByteArray = blob, host: String = "nas.tail1.ts.net", port: Int = 22) =
        PresentedHostKey(host, port, "ssh-ed25519", b)

    @Test fun fingerprintMatchesOpenSsh() = assertEquals("SHA256:KmWFvzmc9ejWm9Vpvp82gBuxFBugddSdEP6FjYAOFJM", Fingerprint.sha256(blob))

    @Test fun unknownWhenNothingStored() =
        assertEquals(HostKeyCheck.Unknown, HostKeyPolicy.check(emptyList(), presented()))

    @Test fun trustedWhenSameKey() {
        val known = listOf(presented().toKnown(1))
        assertEquals(HostKeyCheck.Trusted, HostKeyPolicy.check(known, presented()))
    }

    @Test fun hostIsCaseAndDotInsensitive() {
        val known = listOf(presented().toKnown(1))
        assertEquals(HostKeyCheck.Trusted, HostKeyPolicy.check(known, presented(host = "NAS.tail1.ts.net.")))
    }

    @Test fun changedKeyIsBlocked() {
        val known = listOf(presented().toKnown(1))
        val r = HostKeyPolicy.check(known, presented(b = other))
        assertInstanceOf(HostKeyCheck.Changed::class.java, r)
        assertEquals(known, (r as HostKeyCheck.Changed).known)
    }

    @Test fun differentKeyTypeAlsoCountsAsChanged() {
        val known = listOf(presented().toKnown(1))
        val r = HostKeyPolicy.check(known, PresentedHostKey("nas.tail1.ts.net", 22, "ecdsa-sha2-nistp256", other))
        assertInstanceOf(HostKeyCheck.Changed::class.java, r)
    }

    @Test fun portsAreIndependent() {
        val known = listOf(presented().toKnown(1))
        assertEquals(HostKeyCheck.Unknown, HostKeyPolicy.check(known, presented(b = other, port = 2222)))
    }

    @Test fun ipAndNameAreDifferentHosts() {
        val known = listOf(presented().toKnown(1))
        assertEquals(HostKeyCheck.Unknown, HostKeyPolicy.check(known, presented(host = "100.64.0.1")))
    }
}
