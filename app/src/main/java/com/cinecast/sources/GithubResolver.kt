package com.cinecast.sources

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * Transforma "https://github.com/dono/repo" (ou só "https://github.com/dono") em URLs raw de .m3u/.m3u8.
 * Usa a API pública do GitHub (limite ~60 req/h sem token; por isso o cache em memória).
 */
class GithubResolver(private val http: OkHttpClient) {
    private val cache = HashMap<String, List<String>>()

    private fun api(url: String): JsonElement? = runCatching {
        http.newCall(Request.Builder().url(url).header("Accept", "application/vnd.github+json").build())
            .execute().use { if (it.isSuccessful) Json.parseToJsonElement(it.body!!.string()) else null }
    }.getOrNull()

    suspend fun resolve(repoUrl: String): List<String> = withContext(Dispatchers.IO) {
        cache[repoUrl]?.let { return@withContext it }
        val parts = repoUrl.removePrefix("https://github.com/").trim('/').split('/')
        val repos: List<Pair<String, String>> = if (parts.size >= 2) listOf(parts[0] to parts[1]) else
            (api("https://api.github.com/users/${parts[0]}/repos?per_page=10&sort=updated") as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.let { n -> parts[0] to n } }
                .orEmpty().take(5)

        val found = repos.flatMap { (owner, repo) ->
            val tree = (api("https://api.github.com/repos/$owner/$repo/git/trees/HEAD?recursive=1") as? JsonObject)
                ?.get("tree") as? JsonArray ?: return@flatMap emptyList()
            tree.mapNotNull { (it as? JsonObject)?.get("path")?.jsonPrimitive?.contentOrNull }
                .filter { it.endsWith(".m3u", true) || it.endsWith(".m3u8", true) }
                .sortedByDescending { score(it) }
                .take(3)
                .map { p -> "https://raw.githubusercontent.com/$owner/$repo/HEAD/" + p.split('/').joinToString("/") { s -> URLEncoder.encode(s, "UTF-8").replace("+", "%20") } }
        }
        found.also { cache[repoUrl] = it }
    }

    /** Prefere listas brasileiras. */
    private fun score(path: String): Int {
        val p = path.lowercase()
        return (if ("brasil" in p || "brazil" in p || "/br" in p || p.startsWith("br") || "_br" in p) 10 else 0) +
            (if ("playlist" in p || "lista" in p) 2 else 0) - path.count { it == '/' }
    }
}
