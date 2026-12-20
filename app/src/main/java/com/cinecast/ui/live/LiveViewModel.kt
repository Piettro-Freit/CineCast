package com.cinecast.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinecast.Graph
import com.cinecast.cast.CastItem
import com.cinecast.sources.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class LiveUi(
    val loading: Boolean = true,
    val channels: List<Channel> = emptyList(),
    val groups: List<String> = emptyList(),
    val selectedGroup: String? = null,
    val error: String? = null,
) { val visible get() = if (selectedGroup == null) channels else channels.filter { it.group == selectedGroup } }

class LiveViewModel : ViewModel() {
    private val _ui = MutableStateFlow(LiveUi())
    val ui = _ui.asStateFlow()

    /** Relógio de 30 s: atualiza barra de progresso e "agora/depois". */
    val clock: StateFlow<Long> = flow { while (true) { emit(System.currentTimeMillis()); delay(30_000) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis())

    init { refresh() }

    fun refresh(switchSource: Boolean = false) = viewModelScope.launch {
        _ui.update { it.copy(loading = true, error = null) }
        runCatching { if (switchSource) Graph.sourceManager.switchToNext() else Graph.sourceManager.loadLive() }
            .onSuccess { list ->
                _ui.value = LiveUi(false, list.channels, list.channels.map { it.group }.distinct().sorted(), null, null)
                list.epgUrl?.let { launch { Graph.epg.load(it) } }
            }
            .onFailure { e -> _ui.update { it.copy(loading = false, error = e.message) } }
    }

    fun selectGroup(g: String?) = _ui.update { it.copy(selectedGroup = g) }

    /** Envia o canal para a TV com o programa atual no subtítulo (MediaMetadata). */
    fun cast(ch: Channel): Boolean {
        val (now, next) = Graph.epg.nowNext(ch.epgId)
        val sub = listOfNotNull(now?.let { "Agora: ${it.title}" }, next?.let { "Depois: ${it.title}" })
            .joinToString(" • ").ifEmpty { ch.group }
        return Graph.cast.castChannel(
            CastItem(ch.id, ch.name, sub, ch.logo, ch.streamUrl,
                if (ch.streamUrl.contains(".m3u8")) "application/x-mpegURL" else "video/*", isLive = true)
        )
    }
}
