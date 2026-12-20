package com.cinecast.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import coil.compose.AsyncImage
import com.cinecast.Graph
import com.cinecast.ui.live.LiveScreen
import com.cinecast.ui.search.SearchScreen
import com.cinecast.ui.settings.SettingsScreen
import com.google.android.gms.cast.framework.CastButtonFactory

private enum class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Home("Início", Icons.Default.Home),
    Movies("Filmes/Séries", Icons.Default.Movie),
    Live("TV ao Vivo", Icons.Default.LiveTv),
    Search("Pesquisa", Icons.Default.Search),
    Settings("Ajustes", Icons.Default.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot() {
    var tab by remember { mutableStateOf(Tab.Live) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tab.label) },
                actions = { SourceChip(); CastButton() },
            )
        },
        bottomBar = {
            Column {
                MiniPlayer()
                NavigationBar {
                    Tab.entries.forEach {
                        NavigationBarItem(selected = tab == it, onClick = { tab = it },
                            icon = { Icon(it.icon, it.label) }, label = { Text(it.label, maxLines = 1) })
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.Live -> LiveScreen()
                Tab.Search -> SearchScreen()
                Tab.Settings -> SettingsScreen()
                else -> Placeholder("${tab.label}: etapa 2 (catálogo OMDb/TVmaze, detalhes, temporadas)")
            }
        }
    }
}

@Composable private fun Placeholder(text: String) =
    Box(Modifier.fillMaxSize(), Alignment.Center) { Text(text, style = MaterialTheme.typography.bodyLarge) }

/** Indicador discreto da fonte ativa (Saimo / Mix / Reserva M3U). */
@Composable
fun SourceChip() {
    val a by Graph.sourceManager.active.collectAsState()
    AssistChip(onClick = {}, label = { Text(a.kind?.label ?: "—", style = MaterialTheme.typography.labelSmall) },
        modifier = Modifier.padding(end = 4.dp))
}

@Composable
fun CastButton() = AndroidView(factory = { ctx ->
    MediaRouteButton(ctx).also { CastButtonFactory.setUpMediaRouteButton(ctx, it) }
})

/** Mini-player persistente: aparece enquanto houver sessão Cast. Toque = controle remoto completo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiniPlayer() {
    val st by Graph.cast.state.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    if (!st.connected && !st.reconnecting) return

    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().clickable { expanded = true }) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(st.imageUrl, null, Modifier.size(44.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(st.title ?: "Transmitindo", maxLines = 1, style = MaterialTheme.typography.titleSmall)
                Text(if (st.reconnecting) "Reconectando…" else (st.subtitle ?: st.deviceName.orEmpty()),
                    maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
            IconButton({ Graph.cast.togglePlay() }) { Icon(if (st.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause") }
            IconButton({ Graph.cast.next() }) { Icon(Icons.Default.SkipNext, "Próximo") }
        }
    }
    if (expanded) ModalBottomSheet(onDismissRequest = { expanded = false }) { RemoteControl() }
}

@Composable
private fun RemoteControl() {
    val st by Graph.cast.state.collectAsState()
    Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(st.imageUrl, null, Modifier.size(160.dp))
        Text(st.title ?: "", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
        Text(st.subtitle ?: st.deviceName.orEmpty(), style = MaterialTheme.typography.bodyMedium)
        if (!st.isLive && st.durationMs > 0)
            Slider(st.positionMs.toFloat(), { Graph.cast.seekTo(it.toLong()) }, valueRange = 0f..st.durationMs.toFloat())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton({ Graph.cast.previous() }) { Icon(Icons.Default.SkipPrevious, "Anterior") }
            FilledIconButton({ Graph.cast.togglePlay() }) { Icon(if (st.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause") }
            IconButton({ Graph.cast.next() }) { Icon(Icons.Default.SkipNext, "Próximo") }
            IconButton({ Graph.cast.stop() }) { Icon(Icons.Default.Stop, "Parar") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.VolumeUp, null)
            Slider(st.volume.toFloat(), { Graph.cast.setVolume(it.toDouble()) }, modifier = Modifier.weight(1f).padding(start = 8.dp))
        }
        Spacer(Modifier.height(24.dp))
    }
}

fun toastNotConnected(ctx: android.content.Context) =
    Toast.makeText(ctx, "Conecte a um dispositivo Cast (ícone no topo). Player local: etapa 2.", Toast.LENGTH_SHORT).show()
