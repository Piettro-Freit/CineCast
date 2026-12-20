package com.cinecast.sources

/** Parser simples de #EXTM3U / #EXTINF (tvg-id, tvg-logo, group-title). */
object M3uParser {
    private val attr = Regex("([\\w-]+)=\"([^\"]*)\"")

    fun parse(text: String): ChannelList {
        val out = mutableListOf<Channel>()
        var epgUrl: String? = null
        var name: String? = null
        var attrs: Map<String, String> = emptyMap()

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> {}
                line.startsWith("#EXTM3U") -> {
                    epgUrl = attr.findAll(line)
                        .firstOrNull { it.groupValues[1] in setOf("url-tvg", "x-tvg-url") }
                        ?.groupValues?.get(2)?.substringBefore(',')
                }
                line.startsWith("#EXTINF") -> {
                    attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    name = line.substringAfterLast(',').trim().ifEmpty { attrs["tvg-name"] }
                }
                line.startsWith("#") -> {}
                else -> if (name != null && line.startsWith("http")) {
                    out += Channel(
                        id = attrs["tvg-id"]?.takeIf { it.isNotBlank() } ?: line.hashCode().toString(),
                        name = name!!,
                        logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                        group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: "Outros",
                        streamUrl = line,
                        epgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                    )
                    name = null
                }
            }
        }
        return ChannelList(out, epgUrl)
    }
}
