package com.example.sprach_tagebuch.data

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.File

/** Der Anfang eines Videos als Standbild, höchstens so groß wie nötig. */
fun videoFrame(file: File, maxEdge: Int): Bitmap? = readVideo(file) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        it.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxEdge, maxEdge)
    } else {
        it.getFrameAtTime(0)
    }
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
