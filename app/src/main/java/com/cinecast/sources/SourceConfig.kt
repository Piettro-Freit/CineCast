package com.cinecast.sources

enum class SourceKind(val label: String) { SAIMO("Saimo"), MIX("Mix"), RESERVE("Reserva M3U") }

data class SourceEndpoint(val id: String, val kind: SourceKind, val name: String, val url: String)

data class Channel(
    val id: String,
    val name: String,
    val logo: String?,
    val group: String,
    val streamUrl: String,
    val epgId: String?,
)

data class ChannelList(val channels: List<Channel>, val epgUrl: String?)

/**
 * Configuração central das fontes. Para trocar listas sem republicar o app,
 * aponte REMOTE_INDEX_URL para um JSON: {"live":[...urls], "reserve":[...urls m3u ou repos]}
 * (ponto de extensão: SourceManager.loadRemoteIndex()).
 */
object SourceConfig {
    const val HEALTH_TIMEOUT_SEC = 5L
    const val REMOTE_INDEX_URL = ""   // opcional

    val liveChain = listOf(
        SourceEndpoint("saimo", SourceKind.SAIMO, "Canais Saimo", "https://canais-saimo.pages.dev/"),
        SourceEndpoint("mix", SourceKind.MIX, "Mix Canais", "https://mix-canais.pages.dev/"),
    )

    // Etapa 2 (Filmes/Séries VOD): mesma ideia, outra cadeia.
    val vodChain = listOf(
        SourceEndpoint("saimo-vod", SourceKind.SAIMO, "Filmes Saimo", "https://filmes-saimo.pages.dev/"),
        SourceEndpoint("mix-vod", SourceKind.MIX, "Mix Filmes", "https://mix-filmes.pages.dev/"),
    )

    /** Repositórios reserva. O GithubResolver descobre os .m3u/.m3u8 dentro de cada um. */
    val reserveRepos = listOf(
        "https://github.com/Free-TV/IPTV",
        "https://github.com/iptv-org/iptv",
        "https://github.com/iptv-com/iptv",
        "https://github.com/xKzin/IPTV-Brazuka",
        "https://github.com/stream-net-lab/canais-m3u",
        "https://github.com/notfakelucas/Iptv-Brasil-2026",
        "https://github.com/Ramys/Iptv-Brasil-2026",
        "https://github.com/Llorchico",   // só o usuário: o resolver lista os repositórios dele
    )
}
