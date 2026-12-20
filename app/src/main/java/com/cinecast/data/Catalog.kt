package com.cinecast.data

import com.cinecast.BuildConfig
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** Modelo único usado pela UI, independente da API de origem. */
data class CatalogItem(
    val id: String,
    val source: String,            // "omdb" | "tvmaze"
    val title: String,
    val year: String,
    val isSeries: Boolean,
    val posterUrl: String?,
    val overview: String? = null,
    val rating: Double? = null,
) { val key get() = "$source:$id" }

// ---------------- OMDb (filmes) ----------------
@Serializable
data class OmdbSearchResponse(
    @SerialName("Search") val search: List<OmdbHit> = emptyList(),
    @SerialName("Response") val response: String = "False",
    @SerialName("Error") val error: String? = null,
)

@Serializable
data class OmdbHit(
    @SerialName("Title") val title: String,
    @SerialName("Year") val year: String = "",
    val imdbID: String,
    @SerialName("Type") val type: String = "",
    @SerialName("Poster") val poster: String? = null,
)

@Serializable
data class OmdbDetail(
    @SerialName("Title") val title: String = "",
    @SerialName("Year") val year: String = "",
    @SerialName("Plot") val plot: String? = null,
    @SerialName("Actors") val actors: String? = null,
    @SerialName("Genre") val genre: String? = null,
    @SerialName("Poster") val poster: String? = null,
    val imdbRating: String? = null,
)

interface OmdbApi {
    @GET("/") suspend fun search(
        @Query("s") q: String, @Query("type") type: String? = null, @Query("page") page: Int = 1,
    ): OmdbSearchResponse

    @GET("/") suspend fun detail(@Query("i") imdbId: String, @Query("plot") plot: String = "short"): OmdbDetail
}

// ---------------- TVmaze (séries, sem chave) ----------------
@Serializable data class TvmazeImage(val medium: String? = null, val original: String? = null)
@Serializable data class TvmazeRating(val average: Double? = null)

@Serializable
data class TvmazeShow(
    val id: Int, val name: String, val premiered: String? = null, val summary: String? = null,
    val image: TvmazeImage? = null, val rating: TvmazeRating? = null,
)

@Serializable data class TvmazeSearchHit(val score: Double = 0.0, val show: TvmazeShow)

@Serializable
data class TvmazeEpisode(
    val id: Int, val name: String = "", val season: Int = 0, val number: Int? = null,
    val runtime: Int? = null, val summary: String? = null, val image: TvmazeImage? = null,
)

interface TvmazeApi {
    @GET("search/shows") suspend fun search(@Query("q") q: String): List<TvmazeSearchHit>
    @GET("shows/{id}/episodes") suspend fun episodes(@Path("id") id: Int): List<TvmazeEpisode>
}

// ---------------- Repositório ----------------
class CatalogRepository(private val omdb: OmdbApi, private val tvmaze: TvmazeApi) {

    /** Filmes (OMDb) + séries (TVmaze) em paralelo. Só falha se as duas fontes falharem. */
    suspend fun search(q: String): List<CatalogItem> = coroutineScope {
        val movies = async { runCatching { omdb.search(q, "movie").search.map { it.toItem() } } }
        val shows = async { runCatching { tvmaze.search(q).map { it.show.toItem() } } }
        val m = movies.await(); val s = shows.await()
        if (m.isFailure && s.isFailure) throw m.exceptionOrNull()!!
        m.getOrDefault(emptyList()) + s.getOrDefault(emptyList())
    }

    suspend fun episodes(showId: Int) = tvmaze.episodes(showId)
    suspend fun movieDetail(imdbId: String) = omdb.detail(imdbId, "full")

    private fun OmdbHit.toItem() = CatalogItem(
        id = imdbID, source = "omdb", title = title, year = year.take(4), isSeries = false,
        posterUrl = poster?.takeIf { it.startsWith("http") },
    )

    private fun TvmazeShow.toItem() = CatalogItem(
        id = id.toString(), source = "tvmaze", title = name, year = premiered?.take(4).orEmpty(), isSeries = true,
        posterUrl = image?.medium?.replace("http://", "https://"),
        overview = summary?.replace(Regex("<[^>]*>"), ""), rating = rating?.average,
    )
}

object CatalogClient {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun create(base: OkHttpClient): CatalogRepository {
        val omdbClient = base.newBuilder().addInterceptor { chain ->
            val url = chain.request().url.newBuilder().addQueryParameter("apikey", BuildConfig.OMDB_API_KEY).build()
            chain.proceed(chain.request().newBuilder().url(url).build())
        }.build()
        fun retrofit(baseUrl: String, client: OkHttpClient) = Retrofit.Builder().baseUrl(baseUrl).client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build()

        return CatalogRepository(
            retrofit("https://www.omdbapi.com/", omdbClient).create(OmdbApi::class.java),
            retrofit("https://api.tvmaze.com/", base).create(TvmazeApi::class.java),
        )
    }
}
