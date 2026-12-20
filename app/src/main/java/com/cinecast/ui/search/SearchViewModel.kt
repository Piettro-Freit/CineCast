package com.cinecast.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinecast.Graph
import com.cinecast.data.CatalogItem
import com.cinecast.sources.Channel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*

data class SearchState(
    val loading: Boolean = false,
    val media: List<CatalogItem> = emptyList(),
    val channels: List<Channel> = emptyList(),
    val error: String? = null,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel : ViewModel() {
    val query = MutableStateFlow("")

    val state: StateFlow<SearchState> = query
        .debounce(350)                      // busca em tempo real com debounce
        .map { it.trim() }
        .distinctUntilChanged()
        .flatMapLatest { q ->
            flow {
                if (q.length < 2) { emit(SearchState()); return@flow }
                emit(SearchState(loading = true))
                emit(search(q))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    /** Filmes/séries (OMDb + TVmaze) e canais (inclui os das listas reserva) em paralelo. */
    private suspend fun search(q: String): SearchState = coroutineScope {
        val catalog = async { runCatching { Graph.catalog.search(q) } }
        val live = async { runCatching { Graph.sourceManager.cachedOrLoadLive().channels.filter { it.name.contains(q, true) }.take(30) } }
        val m = catalog.await(); val c = live.await()
        SearchState(
            media = m.getOrDefault(emptyList()),
            channels = c.getOrDefault(emptyList()),
            error = if (m.isFailure && c.isFailure) "Sem resultados (verifique a chave OMDb e a conexão)" else null,
        )
    }
}
