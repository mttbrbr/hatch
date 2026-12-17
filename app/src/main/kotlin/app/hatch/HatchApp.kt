package app.hatch

import android.app.Application
import app.hatch.core.data.HatchData
import app.hatch.core.transport.CryptoProviders
import app.hatch.feature.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class HatchApp : Application() {
    /** Manual DI container; everything app-wide hangs off this. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CryptoProviders.install()
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {
    val data: HatchData by lazy { HatchData.create(app) }

    /** Lives as long as the process, so sessions survive rotation. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val sessions: SessionManager by lazy { SessionManager(data.servers, data.knownHosts, appScope) }
}
