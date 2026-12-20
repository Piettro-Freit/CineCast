package com.cinecast

import android.app.Application
import com.cinecast.cast.CastManager
import com.cinecast.cast.ProgressStore
import com.cinecast.data.SettingsStore
import com.cinecast.data.CatalogClient
import com.cinecast.data.CatalogRepository
import com.cinecast.epg.EpgRepository
import com.cinecast.sources.GithubResolver
import com.cinecast.sources.PlaylistFetcher
import com.cinecast.sources.SourceManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Injeção de dependência manual e leve. Troque por Hilt/Koin quando o projeto crescer. */
object Graph {
    lateinit var http: OkHttpClient; private set
    lateinit var catalog: CatalogRepository; private set
    lateinit var settings: SettingsStore; private set
    lateinit var sourceManager: SourceManager; private set
    lateinit var epg: EpgRepository; private set
    lateinit var cast: CastManager; private set

    fun init(app: Application) {
        http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
        catalog = CatalogClient.create(http)
        settings = SettingsStore(app)
        val fetcher = PlaylistFetcher(http)
        sourceManager = SourceManager(http, fetcher, GithubResolver(http), settings)
        epg = EpgRepository(http)
        cast = CastManager(app, ProgressStore(app)).also { it.init() }
    }
}

class CineCastApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
