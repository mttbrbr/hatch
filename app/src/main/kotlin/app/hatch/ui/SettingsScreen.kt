package app.hatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hatch.core.ui.Hatch
import app.hatch.core.ui.HatchPalette
import app.hatch.core.ui.Kicker
import app.hatch.core.ui.ThemeId
import app.hatch.core.ui.ThemeStore
import app.hatch.core.ui.neonGlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(store: ThemeStore, version: String, onBack: () -> Unit) {
    val theme by store.theme.collectAsStateWithLifecycle()
    val iconFollows by store.iconFollowsTheme.collectAsStateWithLifecycle()
    val p = Hatch.palette

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text("Impostazioni") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Kicker("Tema")
            ThemeId.entries.forEach { id ->
                ThemeCard(HatchPalette.of(id), selected = id == theme) { store.setTheme(id) }
            }

            Kicker("Icona", Modifier.padding(top = 12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, p.hairline, RoundedCornerShape(16.dp))
                    .toggleable(iconFollows, role = Role.Switch) { store.setIconFollowsTheme(it) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Icona abbinata al tema", style = MaterialTheme.typography.titleSmall, color = Color.White)
                    Text(
                        "Il simbolo >_ prende il colore del tema. Alcuni launcher tolgono l'icona dalla home " +
                            "quando cambia: in quel caso aggiungila di nuovo dal cassetto delle app.",
                        style = MaterialTheme.typography.labelSmall,
                        color = p.textMuted,
                    )
                }
                Switch(checked = iconFollows, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
            }

            Kicker("Hatch", Modifier.padding(top = 12.dp))
            Text(
                "Versione $version\nNessuna telemetria, nessun account, nessun servizio esterno.",
                style = MaterialTheme.typography.bodySmall,
                color = p.textMuted,
            )
        }
    }
}

/** A theme as a selectable card: name, swatches and a prompt drawn in its own colors. */
@Composable
private fun ThemeCard(t: HatchPalette, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.neonGlow(t.glow(0.35f), 12.dp, 16.dp, stroke = true) else Modifier)
            .clip(shape)
            .background(Color(0xFF050506))
            .border(1.dp, if (selected) t.accent else t.hairline, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.id.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Color.White)
            if (selected) Text("in uso", style = MaterialTheme.typography.labelSmall, color = t.accent)
        }
        Text(t.id.tagline, style = MaterialTheme.typography.labelMedium, color = t.textMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(t.accent, t.secondary, t.warning, t.danger).forEachIndexed { i, c ->
                Box(
                    Modifier
                        .size(32.dp)
                        .then(if (i == 0) Modifier.neonGlow(c.copy(alpha = 0.5f), 10.dp, 8.dp) else Modifier)
                        .background(c, RoundedCornerShape(8.dp)),
                )
            }
        }
        val term = { i: Int -> Color(t.terminal[i]) }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = term(10))) { append("pi@nas") }
                withStyle(SpanStyle(color = t.textFaint)) { append(":") }
                withStyle(SpanStyle(color = term(12))) { append("~/srv") }
                withStyle(SpanStyle(color = term(16))) { append("$ ls\n") }
                withStyle(SpanStyle(color = term(12))) { append("media  ") }
                withStyle(SpanStyle(color = term(10))) { append("sync.sh  ") }
                withStyle(SpanStyle(color = term(16))) { append("notes.md  ") }
                withStyle(SpanStyle(color = term(1))) { append("core") }
            },
            Modifier
                .fillMaxWidth()
                .background(Color.Black, RoundedCornerShape(8.dp))
                .border(1.dp, t.hairline, RoundedCornerShape(8.dp))
                .padding(10.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
