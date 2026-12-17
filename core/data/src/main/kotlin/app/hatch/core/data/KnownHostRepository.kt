package app.hatch.core.data

import app.hatch.core.model.HostKeyPolicy
import app.hatch.core.model.KnownHostKey
import app.hatch.core.model.PresentedHostKey

class KnownHostRepository internal constructor(private val dao: KnownHostDao) {

    suspend fun find(host: String, port: Int): List<KnownHostKey> =
        dao.find(HostKeyPolicy.normalizeHost(host), port).map { it.toModel() }

    /** Call only after the user explicitly confirmed the fingerprint. */
    suspend fun trust(presented: PresentedHostKey, now: Long = System.currentTimeMillis()) {
        val k = presented.toKnown(now)
        dao.upsert(KnownHostEntity(host = k.host, port = k.port, keyType = k.keyType, blob = k.blob, addedAt = now))
    }

    /** Deliberate user action, e.g. after a legitimate server reinstall. */
    suspend fun forget(host: String, port: Int) = dao.forget(HostKeyPolicy.normalizeHost(host), port)
}
