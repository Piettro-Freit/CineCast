package com.cinecast.ui.search

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.cinecast.Graph
import com.cinecast.cast.CastItem
import com.cinecast.ui.toastNotConnected

@Composable
fun SearchScreen(vm: SearchViewModel = viewModel()) {
    val ctx = LocalContext.current
    val q by vm.query.collectAsState()
    val st by vm.state.collectAsState()

    val voice = remember { VoiceSearchController(ctx) { vm.query.value = it } }
    DisposableEffect(Unit) { onDispose { voice.stop() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) voice.start() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = q, onValueChange = { vm.query.value = it },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            placeholder = { Text("Filmes, séries ou canais…") },
            singleLine = true, shape = RoundedCornerShape(28.dp),
            trailingIcon = {
                // Pulso: o círculo cresce com o volume da voz (onRmsChanged).
                val scale by animateFloatAsState(1f + voice.level.floatValue * 0.7f, label = "pulse")
                Box(contentAlignment = Alignment.Center) {
                    if (voice.listening.value)
                        Box(Modifier.size(40.dp).scale(scale).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)))
                    IconButton(onClick = {
                        if (voice.listening.value) voice.stop() else permission.launch(Manifest.permission.RECORD_AUDIO)
                    }) { Icon(if (voice.listening.value) Icons.Default.MicOff else Icons.Default.Mic, "Pesquisa por voz") }
                }
            },
        )
        if (st.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        st.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp)) }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            if (st.channels.isNotEmpty()) item { Text("Canais ao vivo", style = MaterialTheme.typography.titleMedium) }
            items(st.channels, key = { "c" + it.id + it.streamUrl }) { ch ->
                ListItem(
                    headlineContent = { Text(ch.name) }, supportingContent = { Text(ch.group) },
                    leadingContent = { AsyncImage(ch.logo, null, Modifier.size(48.dp)) },
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickableCast {
                        val ok = Graph.cast.castChannel(CastItem(ch.id, ch.name, ch.group, ch.logo, ch.streamUrl,
                            if (ch.streamUrl.contains(".m3u8")) "application/x-mpegURL" else "video/*", true))
                        if (!ok) toastNotConnected(ctx)
                    },
                )
            }
            if (st.media.isNotEmpty()) item { Text("Filmes e séries", style = MaterialTheme.typography.titleMedium) }
            items(st.media, key = { it.key }) { m ->
                ListItem(
                    headlineContent = { Text(m.title) },
                    supportingContent = { Text("${if (m.isSeries) "Série" else "Filme"} · ${m.year}" + (m.rating?.let { " · ★ %.1f".format(it) } ?: "")) },
                    leadingContent = { AsyncImage(m.posterUrl, null, Modifier.size(56.dp, 84.dp).clip(RoundedCornerShape(8.dp))) },
                )   // etapa 2: abrir tela de detalhes
            }
        }
    }
}

private fun Modifier.clickableCast(onClick: () -> Unit) = this.then(Modifier.clickable(onClick = onClick))
