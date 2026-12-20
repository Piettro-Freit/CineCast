package com.cinecast.ui.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf

/** Envolve o SpeechRecognizer. Deve ser usado na main thread. */
class VoiceSearchController(private val ctx: Context, private val onText: (String) -> Unit) {
    val listening = mutableStateOf(false)
    val level = mutableFloatStateOf(0f)          // 0..1, alimenta a animação de pulso
    private var rec: SpeechRecognizer? = null

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return
        stop()
        rec = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { listening.value = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rms: Float) { level.floatValue = ((rms + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { listening.value = false; level.floatValue = 0f }
                override fun onError(e: Int) { listening.value = false; level.floatValue = 0f }
                override fun onResults(r: Bundle?) {
                    listening.value = false
                    r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText)  // dispara a busca automática
                }
                override fun onPartialResults(r: Bundle?) {
                    r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText)
                }
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            })
        }
    }

    fun stop() { rec?.stopListening(); rec?.destroy(); rec = null; listening.value = false }
}
