package app.hatch.core.data

import android.content.Context

/** Entry point to local storage: one database, one repository per aggregate. */
class HatchData private constructor(db: HatchDatabase) {
    val servers = ServerRepository(db.servers())
    val knownHosts = KnownHostRepository(db.knownHosts())
    val secrets = SecretRepository(db.secrets())
    val snippets = SnippetRepository(db.snippets())

    companion object {
        fun create(context: Context) = HatchData(HatchDatabase.create(context.applicationContext))
    }
}
