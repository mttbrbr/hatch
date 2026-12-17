package app.hatch.feature.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.model.AuthMethod
import app.hatch.core.model.ServerDraft.Field

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerEditScreen(viewModel: ServerEditViewModel, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onDone() }

    val d = state.draft
    val errors = if (state.showErrors) state.errors else emptyMap()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (viewModel.isNew) "Nuovo server" else "Modifica server") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
                },
                actions = { TextButton(onClick = viewModel::save, enabled = state.loaded) { Text("Salva") } },
            )
        },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = d.name,
                onValueChange = { v -> viewModel.edit { it.copy(name = v) } },
                label = { Text("Nome (opzionale)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = d.host,
                onValueChange = viewModel::onHostChanged,
                label = { Text("Host") },
                placeholder = { Text("100.x.y.z, nome.ts.net o utente@host:porta") },
                singleLine = true,
                isError = Field.HOST in errors,
                supportingText = errors[Field.HOST]?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = d.username,
                    onValueChange = { v -> viewModel.edit { it.copy(username = v) } },
                    label = { Text("Utente") },
                    singleLine = true,
                    isError = Field.USERNAME in errors,
                    supportingText = errors[Field.USERNAME]?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(2f),
                )
                OutlinedTextField(
                    value = d.port,
                    onValueChange = { v -> viewModel.edit { it.copy(port = v.filter(Char::isDigit).take(5)) } },
                    label = { Text("Porta") },
                    singleLine = true,
                    isError = Field.PORT in errors,
                    supportingText = errors[Field.PORT]?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f),
                )
            }

            Text("Autenticazione", style = MaterialTheme.typography.titleSmall)
            val methods = AuthMethod.entries
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                methods.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = d.authMethod == m,
                        onClick = { viewModel.edit { it.copy(authMethod = m) } },
                        shape = SegmentedButtonDefaults.itemShape(i, methods.size),
                    ) { Text(m.label()) }
                }
            }
            Text(
                when (d.authMethod) {
                    AuthMethod.PASSWORD -> "La password verrà chiesta alla connessione."
                    AuthMethod.KEY -> "Le chiavi ed25519 arrivano nella tappa 4: per ora verrà chiesta la password."
                    AuthMethod.NONE -> "Per i server con Tailscale SSH: l'identità del tailnet basta, niente password."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
