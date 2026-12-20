package com.cinecast.sources

import com.cinecast.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Cadeia de fallback para TV ao vivo:  Saimo -> Mix -> Listas M3U reserva.
 * Cada tentativa passa por health check (timeout 5s). O usuário pode forçar uma fonte em Ajustes.
 */
class SourceManager(
    http: OkHttpClient,
    private val fetcher: PlaylistFetcher,
    private val github: GithubResolver,
    private val settings: SettingsStore,
) {
    data class Active(val kind: SourceKind?, val label: String)

    private val _active = MutableStateFlow(Active(null, "Sem fonte"))
    val active: StateFlow<Active> = _active.asStateFlow()

    @Volatile private var cached: ChannelList? = null

    private val healthClient = http.newBuilder()
        .callTimeout(SourceConfig.HEALTH_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()

    private sealed interface Candidate {
        data class Primary(val ep: SourceEndpoint) : Candidate
        data class Reserve(val repoUrl: String) : Candidate
    }

    private fun candidates(): List<Candidate> {
        val primaries = SourceConfig.liveChain.map { Candidate.Primary(it) }
        val reserves = SourceConfig.reserveRepos.map { Candidate.Reserve(it) }
        val default = primaries + reserves
        val pref = settings.liveSource ?: return default
        val first = default.firstOrNull {
            (it is Candidate.Primary && it.ep.id == pref) || (it is Candidate.Reserve && it.repoUrl == pref)
        } ?: return default
        return listOf(first) + (default - first)      // preferida primeiro, o resto vira fallback
    }

    suspend fun healthCheck(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            healthClient.newCall(Request.Builder().url(url).header("User-Agent", "CineCast/0.1").build())
                .execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /** Carrega canais percorrendo a cadeia. Lança exceção se TODAS as fontes falharem. */
    suspend fun loadLive(): ChannelList {
        for (c in candidates()) {
            val result = when (c) {
                is Candidate.Primary -> tryPrimary(c.ep)
                is Candidate.Reserve -> tryReserve(c.repoUrl)
            }
            if (result != null && result.channels.isNotEmpty()) { cached = result; return result }
        }
        throw IllegalStateException("Nenhuma fonte de canais respondeu")
    }

    suspend fun cachedOrLoadLive(): ChannelList = cached ?: loadLive()

    private suspend fun tryPrimary(ep: SourceEndpoint): ChannelList? {
        if (!healthCheck(ep.url)) return null
        val list = fetcher.fetchChannels(ep.url)
        if (list.channels.isNotEmpty()) _active.value = Active(ep.kind, ep.name)
        return list
    }

    private suspend fun tryReserve(repoUrl: String): ChannelList? {
        val raws = github.resolve(repoUrl)
        val merged = mutableListOf<Channel>(); var epg: String? = null
        for (raw in raws) fetcher.fetchChannels(raw, depth = 0).let { merged += it.channels; epg = epg ?: it.epgUrl }
        if (merged.isNotEmpty()) _active.value = Active(SourceKind.RESERVE, "Reserva M3U · " + repoUrl.removePrefix("https://github.com/"))
        return ChannelList(merged.distinctBy { it.streamUrl }, epg)
    }

    /** Botão "trocar fonte": Saimo -> Mix -> primeira reserva -> Saimo ... */
    suspend fun switchToNext(): ChannelList {
        val order = SourceConfig.liveChain.map { it.id } + SourceConfig.reserveRepos
        val cur = settings.liveSource ?: order.first()
        settings.liveSource = order[(order.indexOf(cur) + 1) % order.size]
        return loadLive()
    }
}
