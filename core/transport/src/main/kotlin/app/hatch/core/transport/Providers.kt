package app.hatch.core.transport

import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

object CryptoProviders {
    /**
     * Android ships a stripped-down "BC" provider; sshj needs the full BouncyCastle
     * (Ed25519, X25519, ChaCha20-Poly1305). Replace it for this process only.
     */
    fun install() {
        Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
        Security.insertProviderAt(BouncyCastleProvider(), 1)
    }
}
