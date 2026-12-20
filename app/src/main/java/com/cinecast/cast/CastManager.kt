package com.cinecast.cast

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import com.google.android.gms.cast.*
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.concurrent.Executors

/** Item genérico enviável ao Cast: canal ao vivo, filme ou episódio. */
data class CastItem(
    val id: String,
    val title: String,
    val subtitle: String?,        // p.ex. "Agora: Jornal • Depois: Novela"  ou "T1 · E3"
    val imageUrl: String?,
    val url: String,
    val mime: String,
    val isLive: Boolean,
)

data class CastUiState(
    val connected: Boolean = false,
    val reconnecting: Boolean = false,
    val deviceName: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    val imageUrl: String? = null,
    val playing: Boolean = false,
    val isLive: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val volume: Double = 0.0,
)

class CastManager(private val app: Application, private val progress: ProgressStore) {

    private val _state = MutableStateFlow(CastUiState())
    val state: StateFlow<CastUiState> = _state.asStateFlow()

    private var castContext: CastContext? = null
    private var session: CastSession? = null
    private val remote: RemoteMediaClient? get() = session?.remoteMediaClient
    private var lastSaved = 0L

    // ---------- ciclo de vida ----------
    fun init() {
        CastContext.getSharedInstance(app, Executors.newSingleThreadExecutor()).addOnSuccessListener { ctx ->
            castContext = ctx
            ctx.sessionManager.addSessionManagerListener(listener, CastSession::class.java)
            ctx.sessionManager.currentCastSession?.let { attach(it) }   // sessão já ativa ao abrir o app
        }
    }

    private val listener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(s: CastSession, id: String) = attach(s)
        override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) = attach(s)
        override fun onSessionStarting(s: CastSession) {}
        override fun onSessionResuming(s: CastSession, id: String) { _state.value = _state.value.copy(reconnecting = true) }
        override fun onSessionSuspended(s: CastSession, reason: Int) { _state.value = _state.value.copy(reconnecting = true) }
        override fun onSessionStartFailed(s: CastSession, e: Int) { detach() }
        override fun onSessionResumeFailed(s: CastSession, e: Int) { detach() }
        override fun onSessionEnding(s: CastSession) {}
        override fun onSessionEnded(s: CastSession, e: Int) { detach() }
    }

    private fun attach(s: CastSession) {
        session = s
        remote?.registerCallback(callback)
        remote?.addProgressListener({ pos, dur -> onProgress(pos, dur) }, 1000)
        refresh()
        // Foreground Service: mantém sessão + notificação com a tela apagada.
        runCatching { ContextCompat.startForegroundService(app, Intent(app, CastPlaybackService::class.java)) }
    }

    private fun detach() {
        remote?.unregisterCallback(callback)
        session = null
        _state.value = CastUiState()      // o Service percebe e se encerra
    }

    private val callback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() = refresh()
        override fun onMetadataUpdated() = refresh()
    }

    private fun refresh() {
        val s = session ?: return
        val st = remote?.mediaStatus
        val info = st?.mediaInfo
        val md = info?.metadata
        _state.value = CastUiState(
            connected = s.isConnected,
            reconnecting = !s.isConnected,
            deviceName = s.castDevice?.friendlyName,
            title = md?.getString(MediaMetadata.KEY_TITLE),
            subtitle = md?.getString(MediaMetadata.KEY_SUBTITLE),
            imageUrl = md?.images?.firstOrNull()?.url?.toString(),
            playing = st?.playerState == MediaStatus.PLAYER_STATE_PLAYING,
            isLive = info?.streamType == MediaInfo.STREAM_TYPE_LIVE,
            positionMs = remote?.approximateStreamPosition ?: 0,
            durationMs = info?.streamDuration?.takeIf { it > 0 } ?: 0,
            volume = runCatching { s.volume }.getOrDefault(0.0),
        )
    }

    /** Salva "continuar assistindo" a cada ~10 s. */
    private fun onProgress(pos: Long, dur: Long) {
        _state.value = _state.value.copy(positionMs = pos, durationMs = dur.coerceAtLeast(0))
        val info = remote?.mediaInfo ?: return
        if (info.streamType == MediaInfo.STREAM_TYPE_LIVE) return
        val now = System.currentTimeMillis()
        if (now - lastSaved < 10_000) return
        lastSaved = now
        info.customData?.optString("id")?.takeIf { it.isNotEmpty() }?.let { progress.save(it, pos, dur) }
    }

    // ---------- carregar mídia ----------
    private fun CastItem.toMediaInfo(): MediaInfo {
        val md = MediaMetadata(if (isLive) MediaMetadata.MEDIA_TYPE_GENERIC else MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, title)
            subtitle?.let { putString(MediaMetadata.KEY_SUBTITLE, it) }   // <- EPG "agora/depois" aparece na TV
            imageUrl?.let { addImage(WebImage(Uri.parse(it))) }
        }
        return MediaInfo.Builder(url)
            .setStreamType(if (isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(mime)
            .setMetadata(md)
            .setCustomData(JSONObject().put("id", id))
            .build()
    }

    /** Canal ao vivo (também serve para trocar de canal: a sessão continua, só muda o conteúdo). */
    fun castChannel(item: CastItem): Boolean {
        val c = remote ?: return false
        c.load(MediaLoadRequestData.Builder().setMediaInfo(item.toMediaInfo()).setAutoplay(true).build())
        return true
    }

    /** Filme: retoma exatamente de onde parou. */
    fun castMovie(item: CastItem): Boolean {
        val c = remote ?: return false
        c.load(
            MediaLoadRequestData.Builder()
                .setMediaInfo(item.toMediaInfo())
                .setAutoplay(true)
                .setCurrentTime(progress.get(item.id))
                .build()
        )
        return true
    }

    /**
     * Série: envia o episódio atual + todos os seguintes como fila (MediaQueueItem).
     * Ao acabar um, a TV passa sozinha para o próximo, mesmo com o celular bloqueado.
     */
    fun castEpisodes(episodes: List<CastItem>, startIndex: Int): Boolean {
        val c = remote ?: return false
        val queue = episodes.drop(startIndex).map {
            MediaQueueItem.Builder(it.toMediaInfo()).setAutoplay(true).setPreloadTime(20.0).build()
        }
        val data = MediaQueueData.Builder().setItems(queue).setStartIndex(0)
            .setRepeatMode(MediaStatus.REPEAT_MODE_REPEAT_OFF).build()
        c.load(
            MediaLoadRequestData.Builder().setQueueData(data).setAutoplay(true)
                .setCurrentTime(progress.get(episodes[startIndex].id)).build()
        )
        return true
    }

    // ---------- controles ----------
    fun play() { remote?.play() }
    fun pause() { remote?.pause() }
    fun togglePlay() { remote?.togglePlayback() }
    fun next() { remote?.queueNext(null) }
    fun previous() { remote?.queuePrev(null) }
    fun seekTo(ms: Long) { remote?.seek(MediaSeekOptions.Builder().setPosition(ms).build()) }
    fun stop() { castContext?.sessionManager?.endCurrentSession(true) }

    /** direction: +1 / -1 (AudioManager.ADJUST_RAISE / LOWER). Retorna true se consumiu a tecla. */
    fun adjustVolume(direction: Int): Boolean {
        val s = session?.takeIf { it.isConnected } ?: return false
        return runCatching {
            s.volume = (s.volume + direction * 0.05).coerceIn(0.0, 1.0)
            _state.value = _state.value.copy(volume = s.volume)
            true
        }.getOrDefault(false)
    }

    fun setVolume(v: Double) { runCatching { session?.volume = v.coerceIn(0.0, 1.0) } }
}
