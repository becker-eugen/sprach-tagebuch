package com.example.sprach_tagebuch.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.sprach_tagebuch.R

/**
 * Diktieren mit der Spracherkennung des Handys.
 *
 * Android beendet die Erkennung nach jeder Sprechpause. Deshalb startet diese Klasse sie so lange
 * neu, bis [stop] aufgerufen wird oder mehrmals nacheinander niemand etwas gesagt hat.
 * Alle Aufrufe müssen vom Haupt-Thread kommen.
 */
class Dictation(
    private val context: Context,
    private val onText: (String) -> Unit,
    private val onError: (Int) -> Unit,
) {
    enum class State { OFF, LISTENING, FINISHING }

    var state by mutableStateOf(State.OFF)
        private set

    /** Vorläufiger Text, der sich beim Sprechen noch ändert. */
    var partial by mutableStateOf("")
        private set

    /** Lautstärke der Stimme von 0 bis 1, für die Welle auf dem Bildschirm. */
    var level = 0f
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var languageTag = ""
    private var preferOffline = true
    private var silentRounds = 0
    private var busyRetries = 0

    fun start(languageTag: String) {
        if (state != State.OFF) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError(R.string.error_no_recognizer)
            return
        }
        this.languageTag = languageTag
        preferOffline = true
        silentRounds = 0
        busyRetries = 0
        state = State.LISTENING
        listen()
    }

    /** Beendet das Diktat und wartet kurz auf die letzten Wörter. */
    fun stop() {
        if (state != State.LISTENING) return
        state = State.FINISHING
        handler.removeCallbacksAndMessages(null)
        recognizer?.stopListening()
        handler.postDelayed(::finish, FINISH_TIMEOUT_MS)
    }

    /** Beendet sofort und übernimmt, was bis dahin verstanden wurde. */
    fun finish() {
        if (state == State.OFF) return
        commit(partial)
        release()
        state = State.OFF
    }

    private fun listen() {
        val active = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(Listener(it))
            recognizer = it
        }
        active.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName),
        )
    }

    private fun relisten(fresh: Boolean) {
        if (fresh) release()
        handler.postDelayed({ if (state == State.LISTENING) listen() }, RESTART_DELAY_MS)
    }

    private fun commit(text: String) {
        partial = ""
        if (text.isNotBlank()) onText(text)
    }

    private fun release() {
        level = 0f
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
    }

    private fun fail(@StringRes message: Int) {
        finish()
        onError(message)
    }

    /** [owner] sorgt dafür, dass verspätete Meldungen eines alten Erkenners ignoriert werden. */
    private inner class Listener(private val owner: SpeechRecognizer) : RecognitionListener {
        private val current get() = owner === recognizer && state != State.OFF

        override fun onPartialResults(results: Bundle?) {
            if (!current) return
            val text = best(results)
            if (text.isNotBlank()) partial = text
        }

        override fun onResults(results: Bundle?) {
            if (!current) return
            commit(best(results).ifBlank { partial })
            silentRounds = 0
            busyRetries = 0
            if (state == State.FINISHING) finish() else relisten(fresh = false)
        }

        override fun onError(error: Int) {
            if (!current) return
            if (state == State.FINISHING) {
                finish()
                return
            }
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (partial.isNotBlank()) silentRounds = 0 else silentRounds++
                    commit(partial)
                    if (silentRounds >= MAX_SILENT_ROUNDS) finish() else relisten(fresh = true)
                }

                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                -> if (preferOffline) {
                    preferOffline = false
                    relisten(fresh = true)
                } else {
                    fail(R.string.error_language)
                }

                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT ->
                    if (busyRetries++ < MAX_BUSY_RETRIES) relisten(fresh = true) else fail(R.string.error_speech)

                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    fail(R.string.error_network)

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail(R.string.error_permission)

                else -> fail(R.string.error_speech)
            }
        }

        private fun best(results: Bundle?) =
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) {
            // Übliche Werte liegen etwa zwischen -2 (still) und 10 (laut).
            if (current) level = ((rmsdB + 2) / 12).coerceIn(0f, 1f)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private companion object {
        const val RESTART_DELAY_MS = 150L
        const val FINISH_TIMEOUT_MS = 2500L
        const val MAX_SILENT_ROUNDS = 3
        const val MAX_BUSY_RETRIES = 3
    }
}
