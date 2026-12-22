package com.example.sprach_tagebuch.data

import androidx.room.withTransaction
import com.example.sprach_tagebuch.text.addTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Sichert das ganze Tagebuch in eine verschlüsselte ZIP-Datei und holt es wieder zurück. */
class Backup(
    private val database: DiaryDatabase,
    private val folder: File,
    private val cacheDir: File,
) {
    private val dao = database.dao()

    suspend fun write(target: OutputStream, password: String) = withContext(Dispatchers.IO) {
        target.use { out ->
            val entries = dao.all().filter { !it.isBlank }
            // Bei einem Fehler wird der Strom absichtlich nicht abgeschlossen: Eine halbe
            // Sicherung bleibt so als unvollständig erkennbar.
            val encrypted = EncryptingStream(out, password)
            val zip = ZipOutputStream(encrypted)
            // Fotos, Videos und Ton sind schon komprimiert, mehr Aufwand kostet nur Zeit.
            zip.setLevel(Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(INDEX))
            zip.write(toJson(entries).toString().toByteArray())
            zip.closeEntry()
            entries.flatMap { it.attachments }.forEach { attachment ->
                val file = File(folder, attachment.fileName)
                if (file.exists()) {
                    zip.putNextEntry(ZipEntry(FILES + attachment.fileName))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            zip.close()
        }
    }

    /**
     * Fügt die Einträge der Sicherung hinzu und gibt zurück, wie viele neu sind. Vorhandene Einträge
     * bleiben unverändert. Erst wenn die ganze Datei geprüft ist, ändert sich etwas am Tagebuch.
     */
    suspend fun restore(source: InputStream, password: String): Int = withContext(Dispatchers.IO) {
        val staging = File(cacheDir, "restore-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val saved = source.use { unpack(it, password, staging) }
            insertMissing(saved, staging)
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun unpack(source: InputStream, password: String, staging: File): List<DiaryEntry> {
        val decrypted = DecryptingStream(source, password)
        var index: String? = null
        try {
            val zip = ZipInputStream(decrypted)
            while (true) {
                val item = zip.nextEntry ?: break
                val name = item.name.removePrefix(FILES)
                when {
                    item.name == INDEX -> index = zip.readBytes().decodeToString()
                    item.name.startsWith(FILES) && SAFE_NAME.matches(name) ->
                        File(staging, name).outputStream().use { zip.copyTo(it) }
                }
            }
            // Bis zum Ende lesen, damit auch der letzte Block geprüft ist.
            val rest = ByteArray(8192)
            while (decrypted.read(rest) >= 0) Unit
            return fromJson(JSONObject(index ?: throw BrokenBackupException("Inhalt fehlt")))
        } catch (_: ZipException) {
            throw BrokenBackupException("ZIP beschädigt")
        } catch (_: JSONException) {
            throw BrokenBackupException("Inhalt beschädigt")
        }
    }

    private suspend fun insertMissing(saved: List<DiaryEntry>, staging: File): Int {
        val copied = mutableListOf<File>()
        try {
            return database.withTransaction {
                val known = dao.all().map(::fingerprint).toMutableSet()
                var added = 0
                for (item in saved) {
                    if (!known.add(fingerprint(item))) continue
                    val id = dao.insert(item.entry.copy(id = 0))
                    for (attachment in item.attachments) {
                        val file = File(staging, attachment.fileName)
                        if (!file.exists()) continue
                        val target = File(folder, "${UUID.randomUUID()}.${file.extension}")
                        copied += target
                        // Verschieben statt kopieren, sonst bräuchten Videos kurz den doppelten Platz.
                        if (!file.renameTo(target)) file.copyTo(target)
                        dao.insert(attachment.copy(id = 0, entryId = id, fileName = target.name))
                    }
                    added++
                }
                added
            }
        } catch (e: Throwable) {
            copied.forEach { it.delete() }
            throw e
        }
    }

    /** Zwei Einträge gelten als gleich, wenn Zeitpunkt, Text und Zahl der Anhänge übereinstimmen. */
    private fun fingerprint(item: DiaryEntry) =
        listOf(item.entry.createdAt, item.entry.text, item.images.size, item.memos.size, item.videos.size)

    private fun toJson(entries: List<DiaryEntry>) = JSONObject()
        .put("version", 1)
        .put(
            "entries",
            JSONArray(
                entries.map { item ->
                    JSONObject()
                        .put("text", item.entry.text)
                        .put("createdAt", item.entry.createdAt)
                        .put("updatedAt", item.entry.updatedAt)
                        .putOpt("mood", item.entry.mood?.name)
                        .put("tags", JSONArray(item.entry.tags))
                        .putOpt(
                            "place",
                            item.entry.place?.let {
                                JSONObject()
                                    .put("name", it.name)
                                    .put("latitude", it.latitude)
                                    .put("longitude", it.longitude)
                            },
                        )
                        .put(
                            "attachments",
                            JSONArray(
                                item.attachments.map {
                                    JSONObject()
                                        .put("kind", it.kind.name)
                                        .put("file", it.fileName)
                                        .put("durationMs", it.durationMs)
                                },
                            ),
                        )
                },
            ),
        )

    private fun fromJson(json: JSONObject): List<DiaryEntry> {
        if (json.getInt("version") != 1) throw BrokenBackupException("Unbekannte Version")
        return json.getJSONArray("entries").objects().map { item ->
            DiaryEntry(
                Entry(
                    text = item.getString("text"),
                    createdAt = item.getLong("createdAt"),
                    updatedAt = item.getLong("updatedAt"),
                    // Fehlt in Sicherungen vor Version 2.0.
                    mood = Mood.entries.firstOrNull { it.name == item.optString("mood") },
                    // Fehlt in Sicherungen vor Version 3.0.
                    tags = readTags(item.optJSONArray("tags")),
                    // Fehlt in Sicherungen vor Version 3.5 und bei Einträgen ohne Standort.
                    place = item.optJSONObject("place")?.let {
                        Place(it.getString("name"), it.getDouble("latitude"), it.getDouble("longitude"))
                    },
                ),
                item.getJSONArray("attachments").objects().map {
                    val kind = AttachmentKind.entries.firstOrNull { kind -> kind.name == it.getString("kind") }
                    val name = it.getString("file")
                    if (kind == null || !SAFE_NAME.matches(name)) throw BrokenBackupException("Anhang")
                    Attachment(entryId = 0, kind = kind, fileName = name, durationMs = it.getLong("durationMs"))
                },
            )
        }
    }

    private fun readTags(saved: JSONArray?): List<String> {
        var tags = emptyList<String>()
        for (index in 0 until (saved?.length() ?: 0)) tags = addTag(tags, saved!!.getString(index))
        return tags
    }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    private companion object {
        const val INDEX = "tagebuch.json"
        const val FILES = "dateien/"

        /** Nur eigene Dateinamen zulassen, damit eine Datei nie außerhalb des Ordners landet. */
        val SAFE_NAME = Regex("[0-9a-f-]{36}\\.(jpg|m4a|mp4)")
    }
}
