package app.hatch.feature.servers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hatch.core.data.KnownHostRepository
import app.hatch.core.data.SecretRepository
import app.hatch.core.data.ServerRepository
import app.hatch.core.security.KeystoreVault
import app.hatch.core.model.Server
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ServerListViewModel(
    private val repo: ServerRepository,
    private val knownHosts: KnownHostRepository,
    private val secrets: SecretRepository,
    private val vault: KeystoreVault,
) : ViewModel() {

    /** null while loading. */
    val servers: StateFlow<List<Server>?> = repo.servers
        .map<List<Server>, List<Server>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(id: Long) {
        viewModelScope.launch {
            secrets.deletePassword(id)
            vault.delete(KeystoreVault.passwordAlias(id))
            repo.delete(id)
        }
    }

    fun forgetPassword(server: Server) {
        viewModelScope.launch {
            secrets.deletePassword(server.id)
            vault.delete(KeystoreVault.passwordAlias(server.id))
        }
    }

    fun forgetHostKey(server: Server) {
        viewModelScope.launch { knownHosts.forget(server.host, server.port) }
    }
}
