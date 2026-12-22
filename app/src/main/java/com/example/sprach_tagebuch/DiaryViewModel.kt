package com.example.sprach_tagebuch

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
import com.example.sprach_tagebuch.data.Language
import com.example.sprach_tagebuch.data.Mood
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
import java.io.IOException

/** Der gerade geöffnete Eintrag. */
data class Editor(
    val id: Long,
    val createdAt: Long,
    val text: TextFieldValue,
    val mood: Mood?,
    val startTyping: Boolean = false,
)

class DiaryViewModel(application: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(application) {

    private val app = application as DiaryApp
    private val repository = app.repository

    /** null, solange die Datenbank noch lädt. */
    val entries = repository.entries.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var query by mutableStateOf("")
    var editor by mutableStateOf<Editor?>(null)
        private set

    /** Meldung, die der Bildschirm einmal anzeigt. */
    var message by mutableStateOf<Int?>(null)

    var speechLanguage by mutableStateOf(app.settings.speechLanguage)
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

    fun chooseSpeechLanguage(language: Language) {
        app.settings.speechLanguage = language
        speechLanguage = language
        dictation.finish()
    }

    // --- Öffnen, Speichern, Löschen ---

    fun open(id: Long) = launchOpening { load(id) }

    fun createEntry(startDictation: Boolean) = launchOpening {
        load(repository.create())
        if (startDictation) toggleDictation() else editor = editor?.copy(startTyping = true)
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
            Editor(it.id, it.createdAt, TextFieldValue(it.text, TextRange(it.text.length)), it.mood)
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
        dictation.start(speechLanguage.speechTag)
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

    // --- Sicherung ---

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
                withContext(Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(app.contentResolver, target) }
                }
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
    }
}
