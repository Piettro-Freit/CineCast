package com.cinecast.ui

import android.Manifest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity      // AppCompat: MediaRouteButton precisa disso
import androidx.core.app.ActivityCompat
import com.cinecast.Graph

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33)
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { CineCastTheme { AppRoot() } }
    }

    /** Com o app aberto e Cast ativo, Volume +/- controla a TV. (Fora do app, quem faz isso é o VolumeProvider do Service.) */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> Graph.cast.adjustVolume(AudioManager.ADJUST_RAISE) || super.onKeyDown(keyCode, event)
        KeyEvent.KEYCODE_VOLUME_DOWN -> Graph.cast.adjustVolume(AudioManager.ADJUST_LOWER) || super.onKeyDown(keyCode, event)
        else -> super.onKeyDown(keyCode, event)
    }

    // Consome também o KeyUp para o sistema não mostrar o slider do celular.
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) && Graph.cast.state.value.connected) true
        else super.onKeyUp(keyCode, event)
}
