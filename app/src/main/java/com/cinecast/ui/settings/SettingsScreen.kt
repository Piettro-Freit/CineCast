package com.cinecast.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cinecast.Graph
import com.cinecast.sources.SourceConfig
import kotlinx.coroutines.launch

/** Escolha manual da fonte. Extras (economia de dados, sleep timer, PiP, backup JSON) entram aqui na etapa 3. */
@Composable
fun SettingsScreen() {
    val scope = rememberCoroutineScope()
    var pref by remember { mutableStateOf(Graph.settings.liveSource) }
    val options = buildList {
        add(null to "Automático (Saimo → Mix → Reserva)")
        SourceConfig.liveChain.forEach { add(it.id to it.name) }
        SourceConfig.reserveRepos.forEach { add(it to "Reserva: " + it.removePrefix("https://github.com/")) }
    }
    LazyColumn(Modifier.padding(16.dp)) {
        item { Text("Fonte de TV ao vivo", style = MaterialTheme.typography.titleMedium) }
        items(options.size) { i ->
            val (value, label) = options[i]
            Row(Modifier.fillMaxWidth().selectable(pref == value) {
                pref = value; Graph.settings.liveSource = value
                scope.launch { runCatching { Graph.sourceManager.loadLive() } }
            }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(pref == value, null); Text(label, Modifier.padding(start = 12.dp))
            }
        }
    }
}
