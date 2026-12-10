package com.yulia.kosmos.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Captures the actual command after "kosmoc, сюда" (or a tap) was heard/seen.
 * Unlike [WakeWordListener], this keeps the mic open and genuinely waits —
 * up to [TOTAL_TIMEOUT_MS] (15s) — instead of giving up after the ~1-2s
 * silence window Android's recognizer uses by default, which is what made
 * the listening screen flash and disappear before she could say anything.
 */
class CommandListener(private val context: Context) {

    companion object {
        private const val TOTAL_TIMEOUT_MS = 15_000L
    }

    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null
    private var finished = false

    /** [onResult] is called exactly once, with the recognized text or null
     *  if nothing usable was heard within the 15-second window. */
    fun listen(onResult: (String?) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onResult(null)
            return
        }
        finished = false
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(makeListener(onResult))
        }
        startListening()

        timeoutRunnable = Runnable { finish(null, onResult) }
        handler.postDelayed(timeoutRunnable!!, TOTAL_TIMEOUT_MS)
    }

    fun cancel() {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        finished = true
        recognizer?.destroy()
        recognizer = null
    }

    private fun startListening() {
        if (finished) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // Same reasoning as WakeWordListener: force ru-RU rather than
            // trust the device's default locale to actually be Russian.
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Deliberately NOT setting EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_*
            // / MINIMUM_LENGTH here anymore — those extras are inconsistently
            // honored outside stock Pixel firmware, and on her ROM they most
            // likely made every single attempt error out almost instantly,
            // so the 15s window just looked like listening while actually
            // bailing out in a tight loop before she could get a word in.
            // Instead this restarts on every error/empty result, same proven
            // loop WakeWordListener already uses successfully, until it
            // actually hears something or the outer 15s budget runs out.
        }
        runCatching { recognizer?.startListening(intent) }
    }

    private fun restartIfTimeRemains() {
        if (finished) return
        recognizer?.cancel()
        startListening()
    }

    private fun finish(text: String?, onResult: (String?) -> Unit) {
        if (finished) return
        finished = true
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        recognizer?.destroy()
        recognizer = null
        onResult(text?.takeIf { it.isNotBlank() })
    }

    private fun makeListener(onResult: (String?) -> Unit) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            // No match / timeout with nothing said yet — if we still have
            // time left in the 15s window, keep listening instead of
            // bailing out on the very first silence gap.
            restartIfTimeRemains()
        }

        override fun onResults(results: Bundle?) {
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!text.isNullOrBlank()) {
                finish(text, onResult)
            } else {
                restartIfTimeRemains()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
