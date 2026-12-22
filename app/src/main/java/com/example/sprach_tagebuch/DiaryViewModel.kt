package com.example.sprach_tagebuch

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.sprach_tagebuch.audio.Dictation
import com.example.sprach_tagebuch.audio.MemoPlayer
import com.example.sprach_tagebuch.audio.MemoRecorder
import com.example.sprach_tagebuch.data.Appearance
import com.example.sprach_tagebuch.data.Attachment
import com.example.sprach_tagebuch.data.BrokenBackupException
import com.example.sprach_tagebuch.data.ColorTheme
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.Locator
import com.example.sprach_tagebuch.data.Mood
import com.example.sprach_tagebuch.data.PdfExport
import com.example.sprach_tagebuch.data.Place
import com.example.sprach_tagebuch.data.SpeechLanguage
import com.example.sprach_tagebuch.data.WrongPasswordException
import com.example.sprach_tagebuch.text.insertWords
import com.example.sprach_tagebuch.text.withScheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

/** Der gerade geöffnete Eintrag. */
data class Editor(
    val id: Long,
    val createdAt: Long,
    val text: TextFieldValue,
    val mood: Mood?,
    val tags: List<String> = emptyList(),
    val place: Place? = null,
)

class DiaryViewModel(application: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(application) {

    private val app = application as DiaryApp
    private val repository = app.repository

    /** null, solange die Datenbank noch lädt. */
    val entries = repository.entries.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var query by mutableStateOf("")
    var tagFilter by mutableStateOf<String?>(null)
    var editor by mutableStateOf<Editor?>(null)
        private set

    /** Meldung, die der Bildschirm einmal anzeigt. */
    var message by mutableStateOf<Int?>(null)

    var speechLanguage by mutableStateOf(app.settings.speechLanguage)
        private set

    var speechLanguages by mutableStateOf(app.settings.speechLanguages)
        private set

    val dictation = Dictation(application, onText = ::insertDictated, onError = { message = it })
    val recorder = MemoRecorder(application)
    val player = MemoPlayer()

    private var saveJob: Job? = null
    private var opening: Job? = null

    /** Muss fertig sein, bevor neue Einträge entstehen, sonst würde ein frischer mit weggeräumt. */
    private val startup = viewModelScope.launch {
        val openId = saved.get<Long>(OPEN_ID)
        repository.deleteBlankExcept(openId)
        if (openId != null) load(openId)
    }

    var appearance by mutableStateOf(app.settings.appearance)
        private set

    fun chooseAppearance(value: Appearance) {
        app.settings.appearance = value
        appearance = value
    }

    var colorTheme by mutableStateOf(app.settings.colorTheme)
        private set

    fun chooseColorTheme(value: ColorTheme) {
        app.settings.colorTheme = value
        colorTheme = value
    }

    fun chooseSpeechLanguage(language: SpeechLanguage) {
        app.settings.speechLanguage = language
        speechLanguage = language
        dictation.finish()
    }

    /** Wer eine Sprache hinzufügt, möchte sie auch gleich benutzen. */
    fun addSpeechLanguage(language: SpeechLanguage) {
        if (language !in speechLanguages) changeSpeechLanguages(speechLanguages + language)
        chooseSpeechLanguage(language)
    }

    fun removeSpeechLanguage(language: SpeechLanguage) {
        val rest = speechLanguages - language
        if (rest.isEmpty()) return
        changeSpeechLanguages(rest)
        if (speechLanguage == language) chooseSpeechLanguage(rest.first())
    }

    private fun changeSpeechLanguages(languages: List<SpeechLanguage>) {
        app.settings.speechLanguages = languages
        speechLanguages = languages
    }

    // --- Öffnen, Speichern, Löschen ---

    fun open(id: Long) = launchOpening { load(id) }

    /** Beginnt weder Diktat noch Tippen, damit vorher Zeit ist, die Sprache zu wählen. */
    fun createEntry() {
        launchOpening { load(repository.create()) }
    }

    /** Vom Widget: ein offener Eintrag wird gespeichert, danach beginnt das Diktat in einem neuen. */
    var dictationRequested by mutableStateOf(false)

    fun dictateNewEntry() {
        viewModelScope.launch {
            startup.join()
            opening?.join()
            close()
            launchOpening {
                load(repository.create())
                toggleDictation()
            }
        }
    }

    private fun launchOpening(block: suspend () -> Unit) {
        if (editor != null || opening?.isActive == true) return
        opening = viewModelScope.launch {
            startup.join()
            if (editor == null) block()
        }
    }

    private suspend fun load(id: Long) {
        val entry = repository.find(id)?.entry
        saved[OPEN_ID] = entry?.id
        editor = entry?.let {
            Editor(it.id, it.createdAt, TextFieldValue(it.text, TextRange(it.text.length)), it.mood, it.tags, it.place)
        }
    }

    fun changeText(value: TextFieldValue) {
        val old = editor ?: return
        editor = old.copy(text = value)
        if (old.text.text == value.text) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(400)
            repository.saveText(old.id, value.text)
        }
    }

    fun chooseMood(mood: Mood?) {
        val open = editor ?: return
        editor = open.copy(mood = mood)
        app.scope.launch { repository.saveMood(open.id, mood) }
    }

    fun changeTags(tags: List<String>) {
        val open = editor ?: return
        editor = open.copy(tags = tags)
        app.scope.launch { repository.saveTags(open.id, tags) }
    }

    fun changePlace(place: Place?) {
        val open = editor ?: return
        editor = open.copy(place = place)
        app.scope.launch { repository.savePlace(open.id, place) }
    }

    /** Der Eintrag, für den gerade der Standort gesucht wird. */
    var searchingPlaceFor by mutableStateOf<Long?>(null)
        private set
    private var placeSearch: Job? = null

    /** Der Standort landet auch dann im richtigen Eintrag, wenn der inzwischen geschlossen ist. */
    fun findPlace(locale: Locale) {
        val id = editor?.id ?: return
        val locator = Locator(app)
        if (!locator.isEnabled) {
            message = R.string.error_location_off
            return
        }
        placeSearch?.cancel()
        searchingPlaceFor = id
        placeSearch = viewModelScope.launch {
            val place = locator.find(locale)
            searchingPlaceFor = null
            when {
                place == null -> message = R.string.error_location
                editor?.id == id -> changePlace(place)
                else -> repository.savePlace(id, place)
            }
        }
    }

    /** Beendet Mikrofon und Wiedergabe und speichert sofort, etwa wenn die App in den Hintergrund geht. */
    fun pauseAndSave() {
        stopAudio()
        val open = editor ?: return
        saveJob?.cancel()
        app.scope.launch { repository.saveText(open.id, open.text.text) }
    }

    fun close() {
        dictation.finish()
        player.stop()
        val recording = recorder.stop()
        val open = editor ?: return
        saveJob?.cancel()
        editor = null
        saved[OPEN_ID] = null
        app.scope.launch {
            repository.saveText(open.id, open.text.text)
            recording?.let { repository.addAudio(it.entryId, it.file, it.durationMs) }
            repository.deleteIfBlank(open.id)
        }
    }

    fun deleteOpenEntry() {
        dictation.finish()
        player.stop()
        recorder.stop()?.file?.delete()
        val open = editor ?: return
        saveJob?.cancel()
        editor = null
        saved[OPEN_ID] = null
        app.scope.launch { repository.delete(open.id) }
    }

    // --- Diktat und Audio-Memos ---

    fun toggleDictation() {
        if (dictation.state != Dictation.State.OFF) {
            dictation.stop()
            return
        }
        stopAudio()
        dictation.start(speechLanguage.tag)
    }

    fun toggleRecording() {
        if (recorder.current != null) {
            if (!finishRecording()) message = R.string.error_recording
            return
        }
        stopAudio()
        val open = editor ?: return
        if (!recorder.start(open.id, repository.newAudioFile())) message = R.string.error_recording
    }

    fun togglePlayback(memo: Attachment) {
        if (player.playingId == memo.id) {
            player.stop()
            return
        }
        stopAudio()
        if (!player.play(memo.id, repository.file(memo))) message = R.string.error_open
    }

    private fun stopAudio() {
        dictation.finish()
        player.stop()
        finishRecording()
    }

    private fun finishRecording(): Boolean {
        val done = recorder.stop() ?: return false
        app.scope.launch { repository.addAudio(done.entryId, done.file, done.durationMs) }
        return true
    }

    private fun insertDictated(spoken: String) = insert(spoken, capitalize = true)

    private fun insert(words: String, capitalize: Boolean) {
        val text = editor?.text ?: return
        val result = insertWords(text.text, text.selection.min, text.selection.max, words, capitalize)
        changeText(TextFieldValue(result.text, TextRange(result.cursor)))
    }

    // --- App-Sperre ---

    enum class Unlocking { OPEN_APP, TURN_ON }

    var appLock by mutableStateOf(app.settings.appLock)
        private set
    var locked by mutableStateOf(false)
        private set

    /** Wofür gerade Fingerabdruck oder PIN abgefragt wird. */
    private var unlocking: Unlocking? = null

    /** Nach einem Abbruch fragt die App nicht sofort noch einmal, sondern wartet auf den Knopf. */
    private var asked = false

    val shouldAskNow get() = locked && !asked

    /** Ohne Displaysperre am Handy gäbe es keinen Weg zurück in die App, dann bleibt sie offen. */
    fun lock() {
        if (appLock && !locked && app.isPhoneSecured) {
            locked = true
            asked = false
        } else if (unlocking == null) {
            asked = false
        }
    }

    fun startUnlocking(purpose: Unlocking) {
        unlocking = purpose
        asked = true
    }

    fun finishUnlocking(success: Boolean) {
        val purpose = unlocking
        unlocking = null
        if (!success) return
        when (purpose) {
            Unlocking.OPEN_APP -> locked = false
            Unlocking.TURN_ON -> changeAppLock(true)
            null -> Unit
        }
    }

    fun turnOffLock() = changeAppLock(false)

    private fun changeAppLock(on: Boolean) {
        app.settings.appLock = on
        appLock = on
    }

    init {
        lock()
    }

    // --- Erinnerung ---

    var reminderOn by mutableStateOf(app.settings.reminderOn)
        private set
    var reminderMinutes by mutableIntStateOf(app.settings.reminderMinutes)
        private set

    fun changeReminder(on: Boolean, minutes: Int = reminderMinutes) {
        app.settings.reminderOn = on
        app.settings.reminderMinutes = minutes
        reminderOn = on
        reminderMinutes = minutes
        Reminder.schedule(app)
    }

    // --- PDF ---

    fun savePdf(target: Uri, title: String, entries: List<DiaryEntry>, monthHeadings: Boolean) {
        message = R.string.pdf_working
        app.scope.launch {
            message = try {
                withContext(Dispatchers.IO) {
                    val out = app.contentResolver.openOutputStream(target) ?: throw IOException("Ziel nicht beschreibbar")
                    out.use { PdfExport(app.settings.localized(app), repository::file).write(it, title, entries, monthHeadings) }
                }
                R.string.pdf_saved
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                discard(target)
                R.string.export_failed
            }
        }
    }

    /** Legt eine PDF-Datei zum Teilen an, null bei einem Fehler. Die nächste überschreibt sie. */
    suspend fun pdfForAi(
        title: String,
        request: String,
        entries: List<DiaryEntry>,
        sentVideos: Map<Attachment, String>,
    ): File? = withContext(Dispatchers.IO) {
        try {
            val file = File(app.cacheDir, "export").apply { mkdirs() }.resolve("Tagebuch.pdf")
            file.outputStream().use {
                PdfExport(app.settings.localized(app), repository::file)
                    .writeForAi(it, title, request, entries, sentVideos)
            }
            file
        } catch (_: IOException) {
            null
        }
    }

    private suspend fun discard(target: Uri) = withContext(Dispatchers.IO) {
        runCatching { DocumentsContract.deleteDocument(app.contentResolver, target) }
    }

    // --- Sicherung ---

    var backupHintHiddenUntil by mutableStateOf(app.settings.backupHintHiddenUntil)
        private set

    fun postponeBackup() {
        backupHintHiddenUntil = System.currentTimeMillis() + 7 * 24 * 60 * 60 * 1000L
        app.settings.backupHintHiddenUntil = backupHintHiddenUntil
    }

    enum class BackupState { IDLE, SAVING, RESTORING }

    var backupState by mutableStateOf(BackupState.IDLE)
        private set
    var lastBackup by mutableStateOf(app.settings.lastBackup)
        private set

    /** Das Passwort bleibt nur im Arbeitsspeicher, während Android nach dem Speicherort fragt. */
    var backupPassword: String? = null

    fun saveBackup(target: Uri) {
        val password = backupPassword ?: return
        backupPassword = null
        if (backupState != BackupState.IDLE) return
        backupState = BackupState.SAVING
        app.scope.launch {
            message = try {
                val out = withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(target) }
                    ?: throw IOException("Ziel nicht beschreibbar")
                app.backup.write(out, password)
                lastBackup = System.currentTimeMillis()
                app.settings.lastBackup = lastBackup
                R.string.backup_saved
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                discard(target)
                R.string.backup_failed
            } finally {
                backupState = BackupState.IDLE
            }
        }
    }

    /** Ruft [onDone] nur auf, wenn alles geklappt hat; bei falschem Passwort bleibt der Dialog offen. */
    fun restoreBackup(source: Uri, password: String, onWrongPassword: () -> Unit, onDone: () -> Unit) {
        if (backupState != BackupState.IDLE) return
        backupState = BackupState.RESTORING
        app.scope.launch {
            try {
                val input = withContext(Dispatchers.IO) { app.contentResolver.openInputStream(source) }
                    ?: throw IOException("Datei nicht lesbar")
                val added = app.backup.restore(input, password)
                message = if (added > 0) R.string.restore_done else R.string.restore_nothing_new
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: WrongPasswordException) {
                onWrongPassword()
            } catch (_: BrokenBackupException) {
                message = R.string.restore_broken
                onDone()
            } catch (_: Exception) {
                message = R.string.restore_failed
                onDone()
            } finally {
                backupState = BackupState.IDLE
            }
        }
    }

    // --- Bilder und Links ---

    fun addImages(uris: List<Uri>) {
        val id = editor?.id ?: return
        app.scope.launch {
            var failed = false
            for (uri in uris) {
                try {
                    repository.addImage(id, uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
            if (failed) message = R.string.error_image
        }
    }

    /** Legt eine leere Datei an, in die die Kamera-App das Foto oder Video schreibt. */
    fun newCapture(video: Boolean): Uri? {
        val open = editor ?: return null
        val folder = File(app.cacheDir, "camera").apply { mkdirs() }
        // Reste von abgebrochenen Aufnahmen.
        folder.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > DAY) it.delete() }
        val file = File(folder, "${UUID.randomUUID()}.${if (video) VIDEO else "jpg"}")
        // Manche Handys beenden die App, während die Kamera offen ist. Danach muss beides noch bekannt sein.
        saved[CAPTURE_ENTRY] = open.id
        saved[CAPTURE_FILE] = file.path
        return FileProvider.getUriForFile(app, "${app.packageName}.files", file)
    }

    fun finishCapture(taken: Boolean) {
        val id = saved.remove<Long>(CAPTURE_ENTRY) ?: return
        val file = File(saved.remove<String>(CAPTURE_FILE) ?: return)
        val video = file.extension == VIDEO
        app.scope.launch {
            try {
                if (taken) {
                    if (video) repository.addVideo(id, file) else repository.addImage(id, Uri.fromFile(file))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = if (video) R.string.error_video else R.string.error_image
            } finally {
                withContext(Dispatchers.IO) { file.delete() }
            }
        }
    }

    fun insertLink(link: String) = insert(withScheme(link), capitalize = false)

    fun deleteAttachment(attachment: Attachment) {
        if (player.playingId == attachment.id) player.stop()
        app.scope.launch { repository.delete(attachment) }
    }

    fun file(attachment: Attachment) = repository.file(attachment)

    fun entry(id: Long): DiaryEntry? = entries.value?.firstOrNull { it.entry.id == id }

    override fun onCleared() = pauseAndSave()

    private companion object {
        const val OPEN_ID = "open_id"
        const val CAPTURE_ENTRY = "capture_entry"
        const val CAPTURE_FILE = "capture_file"
        const val VIDEO = "mp4"
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
