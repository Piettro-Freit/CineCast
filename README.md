# CineCast (esqueleto)
Chave do OMDb em `local.properties`:  OMDB_API_KEY=...  (séries via TVmaze, sem chave)
Abrir no Android Studio (Ladybug+), sincronizar Gradle e rodar em aparelho com Google Play Services.

app/src/main/java/com/cinecast
├── CineCastApp.kt          Application + Graph (DI manual)
├── data/                   OMDb + TVmaze (Retrofit) + SettingsStore
├── sources/                SourceConfig, SourceManager (fallback), PlaylistFetcher, GithubResolver, M3uParser
├── epg/                    EpgRepository (XMLTV)
├── cast/                   CastOptionsProvider, CastManager, CastPlaybackService, ProgressStore
└── ui/                     MainActivity, AppRoot (abas, mini-player), search/, live/, settings/
(player/ = etapa 2: Media3 local + PiP)
