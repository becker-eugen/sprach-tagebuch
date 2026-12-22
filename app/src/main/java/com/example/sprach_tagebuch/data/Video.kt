package com.example.sprach_tagebuch.data

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.File

/** Der Anfang eines Videos als Standbild, höchstens so groß wie nötig. */
fun videoFrame(file: File, maxEdge: Int): Bitmap? = readVideo(file) { it.frameAt(0, maxEdge) }

/** Bis zu [count] Standbilder, gleichmäßig über das Video verteilt. */
fun videoFrames(file: File, durationMs: Long, count: Int, maxEdge: Int): List<Bitmap> = readVideo(file) { video ->
    frameTimes(durationMs, count).mapNotNull { video.frameAt(it * 1000, maxEdge) }
}.orEmpty()

/** Zeitpunkte in Millisekunden. Kurze Videos bekommen höchstens ein Bild pro Sekunde. */
fun frameTimes(durationMs: Long, count: Int): List<Long> {
    val used = (durationMs / 1000).coerceIn(1, count.toLong())
    return (0 until used).map { durationMs * (2 * it + 1) / (2 * used) }
}

private fun MediaMetadataRetriever.frameAt(micros: Long, maxEdge: Int): Bitmap? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        getScaledFrameAtTime(micros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxEdge, maxEdge)
    } else {
        getFrameAtTime(micros)
    }

fun videoDuration(file: File): Long =
    readVideo(file) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() } ?: 0

/** Bei beschädigten Videos kommt null zurück, damit der Eintrag trotzdem nutzbar bleibt. */
private fun <T> readVideo(file: File, read: (MediaMetadataRetriever) -> T?): T? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.path)
        read(retriever)
    } catch (_: RuntimeException) {
        null
    } finally {
        retriever.release()
    }
}
