package app.hatch

import android.app.Application
import app.hatch.core.data.HatchData
import app.hatch.core.security.KeystoreVault
import app.hatch.core.transport.CryptoProviders
import app.hatch.feature.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import app.hatch.core.ui.ThemeId
import app.hatch.core.ui.ThemeStore
import app.hatch.ui.LauncherIcons

class HatchApp : Application() {
    /** Manual DI container; everything app-wide hangs off this. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CryptoProviders.install()
        container = AppContainer(this)
        // Foreground service follows the set of connected sessions.
        container.appScope.launch(Dispatchers.IO) { container.sweepOrphanSecrets() }
        container.appScope.launch {
            container.sessions.connected.collect { SessionService.sync(this@HatchApp, it) }
        }
        // Launcher icon follows the theme only when the user opted in.
        container.appScope.launch {
            combine(container.themes.theme, container.themes.iconFollowsTheme) { t, follow -> if (follow) t else ThemeId.DEFAULT }
                .distinctUntilChanged()
                .collect { target -> withContext(Dispatchers.IO) { LauncherIcons.apply(this@HatchApp, target) } }
        }
    }
}

class AppContainer(app: Application) {
    val data: HatchData by lazy { HatchData.create(app) }

    /** Lives as long as the process, so sessions survive rotation. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val vault: KeystoreVault by lazy { KeystoreVault(app) }

    val themes = ThemeStore(app)

    val sessions: SessionManager by lazy {
        SessionManager(data.servers, data.knownHosts, data.secrets, vault, appScope)
    }

    /** Deletes Keystore keys whose encrypted record no longer exists (e.g. crash mid-delete). */
    suspend fun sweepOrphanSecrets() {
        val keyIds = data.secrets.keyIds().map(KeystoreVault::keyAlias).toSet()
        val pwIds = data.secrets.passwordServerIds().map(KeystoreVault::passwordAlias).toSet()
        vault.aliases("hatch.key.").filterNot { it in keyIds }.forEach(vault::delete)
        vault.aliases("hatch.pw.").filterNot { it in pwIds }.forEach(vault::delete)
    }
}
