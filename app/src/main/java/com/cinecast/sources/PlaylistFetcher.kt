package com.cinecast.sources

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URL

/**
 * Baixa uma URL e descobre o formato sozinho:
 *  - M3U/M3U8  -> M3uParser
 *  - JSON      -> varredura tolerante (objetos com nome + url)
 *  - HTML      -> procura links .m3u/.m3u8/.json e segue 1 nível
 *
 * ATENÇÃO: não verifiquei o formato real das páginas *.pages.dev. Esta detecção é
 * heurística; quando você me mostrar a resposta real, trocamos por um parser exato.
 */
class PlaylistFetcher(private val http: OkHttpClient) {

    suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).header("User-Agent", "CineCast/0.1").build())
                .execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }

    suspend fun fetchChannels(url: String, depth: Int = 1): ChannelList {
        val body = get(url) ?: return ChannelList(emptyList(), null)
        val head = body.trimStart().take(1)
        return when {
            body.trimStart().startsWith("#EXTM3U") -> M3uParser.parse(body)
            head == "[" || head == "{" -> ChannelList(parseJson(body), null)
            depth > 0 -> followLinks(url, body, depth - 1)
            else -> ChannelList(emptyList(), null)
        }
    }

    private suspend fun followLinks(base: String, html: String, depth: Int): ChannelList {
        val links = Regex("""(?:href|src)=["']([^"']+\.(?:m3u8?|json))["']""", RegexOption.IGNORE_CASE)
            .findAll(html).map { runCatching { URL(URL(base), it.groupValues[1]).toString() }.getOrNull() }
            .filterNotNull().distinct().take(5).toList()
        val all = mutableListOf<Channel>(); var epg: String? = null
        for (l in links) fetchChannels(l, depth).let { all += it.channels; epg = epg ?: it.epgUrl }
        // Links .m3u8 soltos no HTML viram canais.
        if (all.isEmpty()) Regex("""https?://[^"'\s<>]+\.m3u8[^"'\s<>]*""").findAll(html).distinct().take(200).forEach {
            val u = it.value; all += Channel(u.hashCode().toString(), u.substringAfterLast('/').substringBefore('.'), null, "Outros", u, null)
        }
        return ChannelList(all, epg)
    }

    private val urlKeys = listOf("url", "stream", "stream_url", "link", "src", "m3u8", "source")
    private val nameKeys = listOf("name", "title", "channel", "nome")
    private val logoKeys = listOf("logo", "icon", "image", "poster", "thumb")
    private val groupKeys = listOf("group", "category", "categoria", "genre")

    private fun parseJson(text: String): List<Channel> {
        val out = mutableListOf<Channel>()
        fun JsonObject.str(keys: List<String>) =
            keys.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
        fun walk(e: JsonElement) {
            when (e) {
                is JsonArray -> e.forEach(::walk)
                is JsonObject -> {
                    val u = e.str(urlKeys); val n = e.str(nameKeys)
                    if (u != null && n != null && u.startsWith("http"))
                        out += Channel(u.hashCode().toString(), n, e.str(logoKeys), e.str(groupKeys) ?: "Outros", u, e.str(listOf("tvg-id", "epg_id", "id")))
                    else e.values.forEach(::walk)
                }
                else -> {}
            }
        }
        runCatching { walk(Json.parseToJsonElement(text)) }
        return out
    }
}
