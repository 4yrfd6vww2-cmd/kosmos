package com.yulia.kosmos.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.util.Locale

private const val TAG = "WakeWordListener"
private val WAKE_PHRASES = listOf("космос сюда", "космос, сюда", "cosmos this way")

/**
 * Keeps Android's built-in SpeechRecognizer listening in a loop and fires
 * [onWake] when it hears "Космос, сюда" / "Cosmos, this way" — no tap needed.
 * No third-party wake-word engine is used so Yulia doesn't need another
 * account/service; this costs a bit more battery than a dedicated on-device
 * wake-word model, which is a reasonable first pass for the skeleton.
 */
class WakeWordListener(
    private val context: Context,
    private val onWake: () -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null
    private var running = false

    fun start() {
        if (running || !SpeechRecognizer.isRecognitionAvailable(context)) return
        running = true
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
        }
        listenOnce()
    }

    fun stop() {
        running = false
        recognizer?.destroy()
        recognizer = null
    }

    private fun listenOnce() {
        if (!running) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try {
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "startListening failed, retrying shortly", e)
            restartSoon()
        }
    }

    private fun restartSoon() {
        if (!running) return
        recognizer?.cancel()
        listenOnce()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            // Includes ERROR_NO_MATCH / ERROR_SPEECH_TIMEOUT in normal idle operation.
            restartSoon()
        }

        override fun onResults(results: Bundle?) {
            checkForWake(results)
            restartSoon()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            checkForWake(partialResults)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}

        private fun checkForWake(bundle: Bundle?) {
            val matches = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
            val heard = matches.joinToString(" ") { it.lowercase(Locale.getDefault()) }
            if (WAKE_PHRASES.any { heard.contains(it) }) {
                onWake()
            }
        }
    }
}
