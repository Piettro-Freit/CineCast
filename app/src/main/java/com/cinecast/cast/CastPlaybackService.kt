package com.cinecast.cast

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media.VolumeProviderCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.cinecast.Graph
import com.cinecast.ui.MainActivity
import kotlinx.coroutines.*

/**
 * Foreground Service que mantém a sessão Cast "viva" com a tela apagada / app minimizado.
 *
 *  - MediaSession ativa  => o Android a trata como "mídia tocando" e mostra os controles na tela de bloqueio.
 *  - setPlaybackToRemote => as teclas físicas de volume passam a chamar o VolumeProvider (=> volume da TV),
 *    inclusive com a tela apagada e fora do app.
 *  - Notificação com play/pause, anterior, próximo, parar e barra de progresso (vem do PlaybackState).
 */
class CastPlaybackService : Service() {

    private lateinit var session: MediaSessionCompat
    private lateinit var volumeProvider: VolumeProviderCompat
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cast get() = Graph.cast

    override fun onCreate() {
        super.onCreate()
        createChannel()

        volumeProvider = object : VolumeProviderCompat(VolumeProviderCompat.VOLUME_CONTROL_ABSOLUTE, 20, 10) {
            override fun onAdjustVolume(direction: Int) { cast.adjustVolume(direction) }
            override fun onSetVolumeTo(volume: Int) { cast.setVolume(volume / 20.0) }
        }

        session = MediaSessionCompat(this, "CineCastCast").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = cast.play()
                override fun onPause() = cast.pause()
                override fun onSkipToNext() = cast.next()
                override fun onSkipToPrevious() = cast.previous()
                override fun onSeekTo(pos: Long) = cast.seekTo(pos)
                override fun onStop() = cast.stop()
            })
            setPlaybackToRemote(volumeProvider)     // <- teclas de volume => TV
            isActive = true
        }

        // Obrigatório chamar startForeground logo após startForegroundService (< 5 s).
        startFg(buildNotification(cast.state.value))

        scope.launch {
            cast.state.collect { st ->
                // Fica vivo durante "reconnecting" (rede oscilando); só encerra quando a sessão acabou.
                if (!st.connected && !st.reconnecting) { stopSelf(); return@collect }
                volumeProvider.currentVolume = (st.volume * 20).toInt()
                session.setMetadata(
                    MediaMetadataCompat.Builder()
                        .putString(MediaMetadataCompat.METADATA_KEY_TITLE, st.title ?: "Transmitindo")
                        .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, st.subtitle ?: st.deviceName)
                        .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, if (st.isLive) -1 else st.durationMs)
                        .build()
                )
                val actions = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                    PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_STOP or
                    (if (st.isLive) 0L else PlaybackStateCompat.ACTION_SEEK_TO)
                session.setPlaybackState(
                    PlaybackStateCompat.Builder()
                        .setActions(actions)
                        .setState(
                            if (st.playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                            st.positionMs, 1f
                        ).build()
                )
                startFg(buildNotification(st))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> cast.togglePlay()
            ACTION_NEXT -> cast.next()
            ACTION_PREV -> cast.previous()
            ACTION_STOP -> cast.stop()
        }
        return START_NOT_STICKY
    }

    private fun startFg(n: Notification) = ServiceCompat.startForeground(
        this, NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
    )

    private fun action(icon: Int, title: String, act: String): NotificationCompat.Action =
        NotificationCompat.Action(
            icon, title,
            PendingIntent.getService(this, act.hashCode(), Intent(this, CastPlaybackService::class.java).setAction(act),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        )

    private fun buildNotification(st: CastUiState): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(st.title ?: "Transmitindo para a TV")
            .setContentText(st.subtitle ?: st.deviceName ?: "Conectando…")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(action(android.R.drawable.ic_media_previous, "Anterior", ACTION_PREV))
            .addAction(
                if (st.playing) action(android.R.drawable.ic_media_pause, "Pausar", ACTION_TOGGLE)
                else action(android.R.drawable.ic_media_play, "Reproduzir", ACTION_TOGGLE)
            )
            .addAction(action(android.R.drawable.ic_media_next, "Próximo", ACTION_NEXT))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Parar", ACTION_STOP))
            .setStyle(MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Transmissão Cast", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onDestroy() {
        scope.cancel(); session.isActive = false; session.release(); super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null

    companion object {
        const val CHANNEL = "cast_playback"
        const val NOTIF_ID = 42
        const val ACTION_TOGGLE = "com.cinecast.TOGGLE"
        const val ACTION_NEXT = "com.cinecast.NEXT"
        const val ACTION_PREV = "com.cinecast.PREV"
        const val ACTION_STOP = "com.cinecast.STOP"
    }
}
