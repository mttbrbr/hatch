package app.hatch

import android.os.Bundle
import androidx.activity.ComponentActivity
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
import app.hatch.feature.servers.ServerEditScreen
import app.hatch.feature.servers.ServerEditViewModel
import app.hatch.feature.servers.ServerListScreen
import app.hatch.feature.servers.ServerListViewModel
import app.hatch.feature.session.SessionController
import app.hatch.feature.session.SessionScreen
import app.hatch.ui.HatchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as HatchApp).container
        setContent { HatchTheme { HatchNavHost(container) } }
    }
}

private object Routes {
    const val LIST = "servers"
    const val EDIT = "servers/edit?id={id}"
    fun edit(id: Long?) = "servers/edit?id=${id ?: -1}"
    const val SESSION = "session/{id}"
    fun session(id: Long) = "session/$id"
}

@Composable
private fun HatchNavHost(container: AppContainer) {
    val nav = rememberNavController()
    val repo = container.data.servers

    NavHost(nav, startDestination = Routes.LIST) {
        composable(Routes.LIST) {
            val vm: ServerListViewModel = viewModel(factory = viewModelFactory {
                initializer { ServerListViewModel(repo, container.data.knownHosts) }
            })
            ServerListScreen(
                viewModel = vm,
                onAdd = { nav.navigate(Routes.edit(null)) },
                onEdit = { nav.navigate(Routes.edit(it)) },
                onConnect = { nav.navigate(Routes.session(it.id)) },
            )
        }
        composable(
            Routes.EDIT,
            arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
        ) { entry ->
            val id = entry.arguments?.getLong("id")?.takeIf { it > 0 }
            val vm: ServerEditViewModel = viewModel(factory = viewModelFactory {
                initializer { ServerEditViewModel(repo, id) }
            })
            ServerEditScreen(vm, onDone = { nav.popBackStack() })
        }
        composable(Routes.SESSION, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            val controller by produceState<SessionController?>(null, id) { value = container.sessions.open(id) }
            controller?.let { SessionScreen(it, onExit = { nav.popBackStack() }) }
        }
    }
}
