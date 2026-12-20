package com.cinecast.epg

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

data class Program(val title: String, val startMs: Long, val endMs: Long) {
    fun progress(now: Long = System.currentTimeMillis()): Float =
        ((now - startMs).toFloat() / (endMs - startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
}

/** EPG via XMLTV (url-tvg do M3U). Guarda só as próximas 24h para poupar memória. */
class EpgRepository(private val http: OkHttpClient) {
    private val byChannel = ConcurrentHashMap<String, MutableList<Program>>()
    private val _version = MutableStateFlow(0)
    val version = _version.asStateFlow()          // a UI recompõe quando o EPG termina de carregar

    suspend fun load(url: String) = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return@use
                var s: InputStream = r.body!!.byteStream()
                if (url.endsWith(".gz", true)) s = GZIPInputStream(s)
                parse(s)
            }
        }
        _version.value++
    }

    private fun parse(input: InputStream) {
        val now = System.currentTimeMillis()
        val from = now - 3_600_000; val to = now + 24 * 3_600_000
        val p = Xml.newPullParser().apply { setInput(input, null) }
        var ch: String? = null; var start = 0L; var stop = 0L; var title: String? = null
        var ev = p.eventType
        while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) when (p.name) {
                "programme" -> { ch = p.getAttributeValue(null, "channel"); start = date(p.getAttributeValue(null, "start")); stop = date(p.getAttributeValue(null, "stop")); title = null }
                "title" -> if (ch != null && title == null) title = p.nextText()
            } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG && p.name == "programme") {
                if (ch != null && title != null && stop > from && start < to)
                    byChannel.getOrPut(ch) { mutableListOf() }.add(Program(title, start, stop))
                ch = null
            }
            ev = p.next()
        }
        byChannel.values.forEach { l -> l.sortBy { it.startMs } }
    }

    private fun date(s: String?): Long = runCatching {
        val hasTz = s!!.length > 15
        SimpleDateFormat(if (hasTz) "yyyyMMddHHmmss Z" else "yyyyMMddHHmmss", Locale.US)
            .apply { if (!hasTz) timeZone = TimeZone.getTimeZone("UTC") }.parse(s)!!.time
    }.getOrDefault(0L)

    /** Programa atual e o próximo para um canal (id do XMLTV = tvg-id). */
    fun nowNext(epgId: String?, now: Long = System.currentTimeMillis()): Pair<Program?, Program?> {
        val list = epgId?.let { byChannel[it] } ?: return null to null
        val i = list.indexOfFirst { now in it.startMs until it.endMs }
        return if (i >= 0) list[i] to list.getOrNull(i + 1)
        else null to list.firstOrNull { it.startMs > now }
    }
}
