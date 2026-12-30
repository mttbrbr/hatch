package app.hatch

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.hatch.feature.keys.KeysScreen
import app.hatch.feature.keys.KeysViewModel
import app.hatch.feature.servers.ServerEditScreen
import app.hatch.feature.sftp.SftpScreen
import app.hatch.feature.sftp.SftpViewModel
import app.hatch.feature.servers.ServerEditViewModel
import app.hatch.feature.servers.ServerListScreen
import app.hatch.feature.servers.ServerListViewModel
import app.hatch.feature.session.SessionController
import app.hatch.feature.session.SessionScreen
import app.hatch.core.ui.HatchTheme
import app.hatch.ui.SettingsScreen
import androidx.activity.SystemBarStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// FragmentActivity: required by BiometricPrompt.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Light icons on black bars, whatever the system theme.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.BLACK), SystemBarStyle.dark(android.graphics.Color.BLACK))
        super.onCreate(savedInstanceState)
        // No screenshots, screen recording or recents thumbnails of terminal content.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        val container = (application as HatchApp).container
        setContent {
            val theme by container.themes.theme.collectAsStateWithLifecycle()
            HatchTheme(theme) { HatchNavHost(container) }
        }
    }
}

private object Routes {
    const val LIST = "servers"
    const val EDIT = "servers/edit?id={id}"
    fun edit(id: Long?) = "servers/edit?id=${id ?: -1}"
    const val SESSION = "session/{id}"
    fun session(id: Long) = "session/$id"
    const val KEYS = "keys"
    const val SETTINGS = "settings"
    const val FILES = "files/{id}"
    fun files(id: Long) = "files/$id"
}

@Composable
private fun HatchNavHost(container: AppContainer) {
    val nav = rememberNavController()
    val repo = container.data.servers

    NavHost(nav, startDestination = Routes.LIST) {
        composable(Routes.LIST) {
            val vm: ServerListViewModel = viewModel(factory = viewModelFactory {
                initializer { ServerListViewModel(repo, container.data.knownHosts, container.data.secrets, container.vault) }
            })
            val connected by container.sessions.connected.collectAsStateWithLifecycle()
            ServerListScreen(
                viewModel = vm,
                connectedIds = connected.mapTo(HashSet()) { it.id },
                onAdd = { nav.navigate(Routes.edit(null)) },
                onEdit = { nav.navigate(Routes.edit(it)) },
                onConnect = { nav.navigate(Routes.session(it.id)) },
                onKeys = { nav.navigate(Routes.KEYS) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(container.themes, BuildConfig.VERSION_NAME, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.EDIT,
            arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
        ) { entry ->
            val id = entry.arguments?.getLong("id")?.takeIf { it > 0 }
            val vm: ServerEditViewModel = viewModel(factory = viewModelFactory {
                initializer { ServerEditViewModel(repo, container.data.secrets, id) }
            })
            ServerEditScreen(vm, onDone = { nav.popBackStack() }, onManageKeys = { nav.navigate(Routes.KEYS) })
        }
        composable(Routes.KEYS) {
            val vm: KeysViewModel = viewModel(factory = viewModelFactory {
                initializer { KeysViewModel(container.data.secrets, repo, container.vault) }
            })
            KeysScreen(vm, onBack = { nav.popBackStack() })
        }
        composable(Routes.FILES, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm: SftpViewModel = viewModel(factory = viewModelFactory {
                initializer { SftpViewModel(open = { container.sessions.existing(id)?.openFiles() }) }
            })
            SftpScreen(vm, title = container.sessions.existing(id)?.server?.displayName ?: "Files", onBack = { nav.popBackStack() })
        }
        composable(Routes.SESSION, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            val controller by produceState<SessionController?>(null, id) { value = container.sessions.open(id) }
            NotificationPermission()
            controller?.let {
                SessionScreen(
                    controller = it,
                    snippets = container.data.snippets,
                    onOpenFiles = { nav.navigate(Routes.files(id)) },
                    onExit = { nav.popBackStack() },
                )
            }
        }
    }
}

/** Asks once for notifications so the "session active" notice is visible (service works either way). */
@Composable
private fun NotificationPermission() {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
