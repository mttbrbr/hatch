package app.hatch.core.model

/** An SSH private key stored encrypted by the Keystore vault. Only public data is readable. */
class StoredKey(
    val id: String,
    val name: String,
    val type: String,
    val publicBlob: ByteArray,
    val comment: String,
    val iv: ByteArray,
    val ciphertext: ByteArray,
    val createdAt: Long,
) {
    val fingerprint: String get() = Fingerprint.sha256(publicBlob)

    /** Authenticated data binding the ciphertext to this key id. */
    val aad: String get() = aadFor(id)

    companion object {
        fun aadFor(id: String) = "hatch-key:$id"
    }
}

/** A server password stored encrypted by the Keystore vault. */
class StoredPassword(val serverId: Long, val iv: ByteArray, val ciphertext: ByteArray) {
    companion object {
        /**
         * Binds the password to where it may be sent: editing host, port or user
         * makes the stored password undecryptable, so it is never sent to a new destination.
         */
        fun aadFor(server: Server) =
            "hatch-pw:${server.id}:${HostKeyPolicy.normalizeHost(server.host)}:${server.port}:${server.username}"
    }
}
