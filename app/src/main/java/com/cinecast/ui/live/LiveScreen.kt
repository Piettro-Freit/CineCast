package com.cinecast.ui.live

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.cinecast.Graph
import com.cinecast.sources.Channel
import com.cinecast.ui.toastNotConnected
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LiveScreen(vm: LiveViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val now by vm.clock.collectAsState()
    val epgVersion by Graph.epg.version.collectAsState()      // recompõe quando o EPG chega
    val cast by Graph.cast.state.collectAsState()
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(ui.selectedGroup == null, { vm.selectGroup(null) }, { Text("Todos") }) }
                items(ui.groups) { g -> FilterChip(ui.selectedGroup == g, { vm.selectGroup(g) }, { Text(g) }) }
            }
            // Botão de fallback: Saimo -> Mix -> Reserva
            IconButton({ vm.refresh(switchSource = true) }) { Icon(Icons.Default.SwapHoriz, "Trocar fonte") }
        }

        when {
            ui.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }   // troque por shimmer na etapa 2
            ui.error != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ui.error!!); Button({ vm.refresh() }) { Text("Tentar novamente") }
                }
            }
            else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ui.visible, key = { it.id + it.streamUrl }) { ch ->
                    @Suppress("UNUSED_VARIABLE") val epgTick = epgVersion
                    ChannelRow(ch, now, playingTitle = cast.title) { if (!vm.cast(ch)) toastNotConnected(ctx) }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(ch: Channel, now: Long, playingTitle: String?, onClick: () -> Unit) {
    val (cur, next) = Graph.epg.nowNext(ch.epgId, now)
    val hm = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Card(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(ch.logo, null, Modifier.size(56.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row {
                    Text(ch.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                    if (playingTitle == ch.name) Text("● no ar na TV", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                }
                if (cur != null) {
                    Text("${hm.format(Date(cur.startMs))}–${hm.format(Date(cur.endMs))}  ${cur.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    LinearProgressIndicator(progress = { cur.progress(now) }, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    next?.let { Text("Depois: ${hm.format(Date(it.startMs))} ${it.title}", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                } else Text(ch.group, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
