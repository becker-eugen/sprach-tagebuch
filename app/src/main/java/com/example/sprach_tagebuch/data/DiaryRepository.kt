package com.example.sprach_tagebuch.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

class DiaryRepository(private val context: Context, private val dao: DiaryDao) {

    val folder = File(context.filesDir, "attachments").apply { mkdirs() }

    val entries: Flow<List<DiaryEntry>> = dao.observeAll()

    suspend fun find(id: Long): DiaryEntry? = dao.find(id)

    suspend fun create(now: Long = System.currentTimeMillis()): Long = dao.insert(Entry(createdAt = now))

    suspend fun saveText(id: Long, text: String) = dao.updateText(id, text, System.currentTimeMillis())

    suspend fun saveMood(id: Long, mood: Mood?) = dao.updateMood(id, mood)

    suspend fun saveTags(id: Long, tags: List<String>) = dao.updateTags(id, tags)

    suspend fun savePlace(id: Long, place: Place?) =
        dao.updatePlace(id, place?.name, place?.latitude, place?.longitude)

    fun file(attachment: Attachment) = File(folder, attachment.fileName)

    fun newAudioFile() = File(folder, "${UUID.randomUUID()}.m4a")

    suspend fun addAudio(entryId: Long, file: File, durationMs: Long) {
        dao.insert(
            Attachment(
                entryId = entryId,
                kind = AttachmentKind.AUDIO,
                fileName = file.name,
                durationMs = durationMs,
            ),
        )
    }

    /** Kopiert ein Bild verkleinert in die App, damit es auch bleibt, wenn das Original gelöscht wird. */
    suspend fun addImage(entryId: Long, source: Uri) = withContext(Dispatchers.IO) {
        val bitmap = readImage(source)
        val target = File(folder, "${UUID.randomUUID()}.jpg")
        try {
            target.outputStream().use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) throw IOException("JPEG")
            }
            dao.insert(Attachment(entryId = entryId, kind = AttachmentKind.IMAGE, fileName = target.name))
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    /** Übernimmt ein aufgenommenes Video unverändert. [source] ist danach verschoben. */
    suspend fun addVideo(entryId: Long, source: File) = withContext(Dispatchers.IO) {
        if (source.length() == 0L) throw IOException("Video ist leer")
        val target = File(folder, "${UUID.randomUUID()}.mp4")
        try {
            if (!source.renameTo(target)) source.copyTo(target)
            dao.insert(
                Attachment(
                    entryId = entryId,
                    kind = AttachmentKind.VIDEO,
                    fileName = target.name,
                    durationMs = videoDuration(target),
                ),
            )
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    suspend fun delete(attachment: Attachment) {
        dao.deleteAttachment(attachment.id)
        withContext(Dispatchers.IO) { file(attachment).delete() }
    }

    suspend fun delete(id: Long) {
        val files = dao.find(id)?.attachments.orEmpty().map(::file)
        dao.delete(id)
        withContext(Dispatchers.IO) { files.forEach { it.delete() } }
    }

    suspend fun deleteIfBlank(id: Long) {
        if (dao.find(id)?.isBlank == true) delete(id)
    }

    /** Räumt leere Einträge weg, die übrig bleiben, wenn Android die App beim Schreiben beendet. */
    suspend fun deleteBlankExcept(openId: Long?) {
        dao.all().filter { it.isBlank && it.entry.id != openId }.forEach { dao.delete(it.entry.id) }
    }

    private fun readImage(source: Uri): Bitmap {
        val resolver = context.contentResolver
        fun open() = resolver.openInputStream(source) ?: throw IOException("Bild nicht lesbar")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
        }
        val bitmap = open().use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Bildformat nicht unterstützt")

        // Handykameras speichern die Drehung nur als Hinweis; hier wird sie fest übernommen.
        val degrees = try {
            open().use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        } catch (_: IOException) {
            0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    companion object {
        private const val MAX_EDGE = 2048

        fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
            var size = 1
            while (maxOf(width, height) / size > maxEdge) size *= 2
            return size
        }
    }
}
