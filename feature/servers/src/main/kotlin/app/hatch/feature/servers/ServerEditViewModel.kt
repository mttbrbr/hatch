package app.hatch.feature.servers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hatch.core.data.SecretRepository
import app.hatch.core.data.ServerRepository
import app.hatch.core.model.StoredKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import app.hatch.core.model.ServerDraft
import app.hatch.core.model.SshTargetParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ServerEditViewModel(
    private val repo: ServerRepository,
    secrets: SecretRepository,
    private val serverId: Long?,
) : ViewModel() {

    val keys: StateFlow<List<StoredKey>> = secrets.keys
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())


    data class State(
        val draft: ServerDraft = ServerDraft(),
        val loaded: Boolean = false,
        /** Errors are shown only after the first save attempt. */
        val showErrors: Boolean = false,
        val saved: Boolean = false,
    ) {
        val errors get() = draft.errors()
    }

    private val _state = MutableStateFlow(State(loaded = serverId == null))
    val state: StateFlow<State> = _state.asStateFlow()

    val isNew get() = serverId == null

    init {
        if (serverId != null) viewModelScope.launch {
            val s = repo.get(serverId)
            _state.update { it.copy(draft = s?.let(ServerDraft::from) ?: ServerDraft(), loaded = true) }
        }
    }

    fun edit(transform: (ServerDraft) -> ServerDraft) = _state.update { it.copy(draft = transform(it.draft)) }

    /** Lets the user paste "user@host:port" into the host field. */
    fun onHostChanged(text: String) {
        val trimmed = text.trim()
        if ('@' in trimmed || trimmed.startsWith("ssh://")) {
            SshTargetParser.parse(trimmed).onSuccess { t -> edit { it.withTarget(t) }; return }
        }
        edit { it.copy(host = text) }
    }

    fun save() {
        val server = _state.value.draft.toServer()
        if (server == null) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        viewModelScope.launch {
            repo.save(server)
            _state.update { it.copy(saved = true) }
        }
    }
}
