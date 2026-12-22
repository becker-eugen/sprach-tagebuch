package com.example.sprach_tagebuch.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import kotlin.math.sqrt

class Recording(val entryId: Long, val file: File, val startedAt: Long)

class FinishedRecording(val entryId: Long, val file: File, val durationMs: Long)

class MemoRecorder(private val context: Context) {
    var current by mutableStateOf<Recording?>(null)
        private set
    private var recorder: MediaRecorder? = null

    /** Lautstärke von 0 bis 1 seit der letzten Abfrage. */
    fun level(): Float = try {
        sqrt((recorder?.maxAmplitude ?: 0) / 32_767f)
    } catch (_: IllegalStateException) {
        0f
    }

    /** Gibt false zurück, wenn das Mikrofon nicht gestartet werden konnte. */
    fun start(entryId: Long, file: File): Boolean {
        @Suppress("DEPRECATION")
        val new = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            new.setAudioSource(MediaRecorder.AudioSource.MIC)
            new.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            new.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            new.setAudioSamplingRate(44_100)
            new.setAudioEncodingBitRate(96_000)
            new.setOutputFile(file.path)
            new.prepare()
            new.start()
        } catch (e: Exception) {
            if (e !is IOException && e !is RuntimeException) throw e
            new.release()
            file.delete()
            return false
        }
        recorder = new
        current = Recording(entryId, file, SystemClock.elapsedRealtime())
        return true
    }

    /** Gibt null zurück, wenn die Aufnahme zu kurz war und nichts gespeichert wurde. */
    fun stop(): FinishedRecording? {
        val recording = current ?: return null
        val active = recorder
        recorder = null
        current = null
        return try {
            active?.stop()
            FinishedRecording(
                recording.entryId,
                recording.file,
                SystemClock.elapsedRealtime() - recording.startedAt,
            )
        } catch (_: RuntimeException) {
            recording.file.delete()
            null
        } finally {
            active?.release()
        }
    }
}

class MemoPlayer {
    var playingId by mutableStateOf<Long?>(null)
        private set
    private var player: MediaPlayer? = null

    fun play(id: Long, file: File): Boolean {
        stop()
        val new = MediaPlayer()
        try {
            new.setDataSource(file.path)
            new.setOnCompletionListener { stop() }
            new.prepare()
            new.start()
        } catch (e: Exception) {
            if (e !is IOException && e !is RuntimeException) throw e
            new.release()
            return false
        }
        player = new
        playingId = id
        return true
    }

    fun stop() {
        player?.release()
        player = null
        playingId = null
    }
}
