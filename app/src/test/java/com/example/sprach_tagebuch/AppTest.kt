package com.example.sprach_tagebuch

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.sprach_tagebuch.audio.Dictation
import com.example.sprach_tagebuch.data.BrokenBackupException
import com.example.sprach_tagebuch.data.ColorTheme
import com.example.sprach_tagebuch.data.DiaryDatabase
import com.example.sprach_tagebuch.data.Language
import com.example.sprach_tagebuch.data.Mood
import com.example.sprach_tagebuch.data.WrongPasswordException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w400dp-h860dp-xhdpi")
class AppTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as DiaryApp
    private val model get() = androidx.lifecycle.ViewModelProvider(rule.activity)[DiaryViewModel::class.java]

    @Before
    fun setUp() {
        shadowOf(app as Application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val service = ComponentName(app, "FakeRecognition")
        shadowOf(app.packageManager).addServiceIfNotPresent(service)
        shadowOf(app.packageManager).addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    private fun saved() = runBlocking { app.repository.entries.first() }

    private fun words(text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
    }

    private fun recognizer() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    /** Wartet auf Datenbank, Hintergrundarbeit und Oberfläche. */
    private fun waitFor(idleUi: Boolean = true, condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (true) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (idleUi) rule.waitForIdle()
            if (condition()) return
            check(System.nanoTime() < end) { "Bedingung nicht erfüllt" }
            Thread.sleep(20)
        }
    }

    /** Legt ein Bild des Bildschirms in build/screenshots ab. */
    private fun screenshot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `tippen, speichern, wieder oeffnen, loeschen`() {
        waitFor { rule.onAllNodes(hasText("Noch keine Einträge")).fetchSemanticsNodes().isNotEmpty() }
        screenshot("1-leer")
        rule.onNodeWithContentDescription("Schreiben").performClick()
        waitFor { model.editor != null }
        rule.onNode(hasSetTextAction()).performTextInput("Heute war ein guter Tag. https://example.org")
        rule.onNodeWithText("https://example.org").assertIsDisplayed()
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitFor { rule.onAllNodes(hasText("Heute war", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Heute war ein guter Tag. https://example.org", saved().single().entry.text)

        rule.onNodeWithText("Heute war", substring = true).performClick()
        waitFor { model.editor != null }
        rule.onNodeWithContentDescription("Löschen").performClick()
        rule.onNodeWithText("Löschen").performClick()
        waitFor { saved().isEmpty() }
    }

    @Test
    fun `leerer Eintrag wird nicht behalten`() {
        rule.onNodeWithContentDescription("Schreiben").performClick()
        waitFor { model.editor != null }
        rule.runOnUiThread { model.close() }
        waitFor { saved().isEmpty() }
    }

    @Test
    fun `diktieren ueber mehrere Sprechpausen`() {
        rule.onNodeWithContentDescription("Sprechen").performClick()
        waitFor { model.dictation.state == Dictation.State.LISTENING }
        assertEquals("de-DE", recognizer().lastRecognizerIntent.getStringExtra("android.speech.extra.LANGUAGE"))
        rule.runOnUiThread { recognizer().triggerOnPartialResults(words("heute war")) }
        rule.onNodeWithText("heute war").assertIsDisplayed()
        screenshot("2-diktat")
        rule.runOnUiThread { recognizer().triggerOnResults(words("heute war ich in der Schule")) }
        rule.waitForIdle()
        assertEquals("Heute war ich in der Schule", model.editor?.text?.text)
        assertEquals(Dictation.State.LISTENING, model.dictation.state)

        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
        rule.runOnUiThread { recognizer().triggerOnPartialResults(words("und danach")) }
        rule.runOnUiThread { model.close() }
        waitFor { saved().singleOrNull()?.entry?.text == "Heute war ich in der Schule und danach" }
        assertNull(model.editor)
    }

    @Test
    fun `fehlende Offline-Sprache faellt zurueck, Netzfehler wird gemeldet`() {
        rule.onNodeWithContentDescription("Sprechen").performClick()
        waitFor { model.dictation.state == Dictation.State.LISTENING }
        val offline = "android.speech.extra.PREFER_OFFLINE"
        assertTrue(recognizer().lastRecognizerIntent.getBooleanExtra(offline, false))
        rule.runOnUiThread { recognizer().triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
        assertEquals(false, recognizer().lastRecognizerIntent.getBooleanExtra(offline, true))
        rule.runOnUiThread { recognizer().triggerOnError(SpeechRecognizer.ERROR_NETWORK) }
        rule.onNodeWithText("keine Verbindung", substring = true).assertExists()
        assertEquals(Dictation.State.OFF, model.dictation.state)
    }

    @Test
    fun `Audio-Memo und Bild bleiben am Eintrag, Loeschen entfernt die Dateien`() {
        rule.onNodeWithContentDescription("Schreiben").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Audio-Memo").performClick()
        waitFor { model.recorder.current != null }
        val memo = model.recorder.current!!.file.apply { writeText("ton") }
        rule.onNodeWithText("Stopp").performClick()
        waitFor { saved().single().memos.size == 1 }

        val source = File(app.cacheDir, "foto.png")
        Bitmap.createBitmap(3000, 1500, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFFD9773F.toInt())
            source.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        rule.runOnUiThread { model.addImages(listOf(android.net.Uri.fromFile(source))) }
        waitFor { saved().single().images.size == 1 }
        rule.runOnUiThread { model.insertLink("example.org") }
        val until = System.nanoTime() + 1_000_000_000
        waitFor { System.nanoTime() > until }
        screenshot("3-anhaenge")
        val image = model.file(saved().single().images.single())
        assertTrue(image.exists() && memo.exists())
        rule.runOnUiThread { model.deleteOpenEntry() }
        waitFor { saved().isEmpty() && !image.exists() && !memo.exists() }
    }

    @Test
    fun `Liste, Suche, Export und Sprachwechsel`() {
        val day = 24 * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        runBlocking {
            listOf(
                0L to "Heute in der Schule Kotlin gelernt. Danach mit Anna spazieren gewesen, es war kalt, aber sonnig.",
                2 * day to "Сегодня звонила мама, долго говорили о планах на Новый год.",
                40 * day to "Erster Tag mit der neuen App-Idee.",
            ).forEach { (age, text) ->
                app.repository.saveText(app.repository.create(now - age), text)
            }
        }
        waitFor { rule.onAllNodes(hasText("Kotlin", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        screenshot("4-liste")

        rule.onNode(hasSetTextAction()).performTextInput("МАМА")
        rule.waitForIdle()
        rule.onNodeWithText("Kotlin", substring = true).assertDoesNotExist()
        rule.onNodeWithText("мама", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Leeren").performClick()

        rule.onNodeWithContentDescription("Export und KI").performClick()
        rule.onNodeWithText("Zur Zusammenfassung an eine KI senden").performClick()
        rule.waitForIdle()
        val chooser = shadowOf(rule.activity).nextStartedActivity
        @Suppress("DEPRECATION")
        val sent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(sent, sent.startsWith("Bitte fasse") && "Kotlin" in sent && "мама" in sent)
        assertTrue(sent, "Erster Tag" !in sent)

        app.settings.appLanguage = Language.RUSSIAN
        rule.activityRule.scenario.recreate()
        waitFor { rule.onAllNodes(hasContentDescription("Говорить")).fetchSemanticsNodes().isNotEmpty() }
        screenshot("5-russisch")
        app.settings.appLanguage = null
    }

    @Test
    fun `Sicherung mit Anhaengen kommt vollstaendig zurueck`() {
        val photo = kotlin.random.Random(1).nextBytes(700_000)
        val id = runBlocking {
            val id = app.repository.create(1_000_000)
            app.repository.saveText(id, "Привет, schöner Tag")
            val memo = app.repository.newAudioFile().apply { writeBytes(photo) }
            app.repository.addAudio(id, memo, 4200)
            app.repository.saveMood(id, Mood.CALM)
            id
        }
        val file = File(app.cacheDir, "test.tagebuch")
        runBlocking { app.backup.write(file.outputStream(), "geheim123") }
        assertTrue("Klartext in Datei", "schöner" !in file.readBytes().toString(Charsets.UTF_8))

        // Schon vorhanden: nichts wird doppelt angelegt.
        assertEquals(0, runBlocking { app.backup.restore(file.inputStream(), "geheim123") })
        runBlocking { app.repository.delete(id) }
        assertTrue(app.repository.folder.listFiles()!!.isEmpty())

        val wrong = runCatching { runBlocking { app.backup.restore(file.inputStream(), "geheim124") } }
        assertTrue(wrong.exceptionOrNull().toString(), wrong.exceptionOrNull() is WrongPasswordException)
        val bytes = file.readBytes()
        val damaged = bytes.copyOf().also { it[bytes.size - 300_000] = (it[bytes.size - 300_000] + 1).toByte() }
        for (broken in listOf(damaged, bytes.copyOf(bytes.size - 5), bytes.copyOf(300_000), ByteArray(0), ByteArray(90))) {
            val result = runCatching { runBlocking { app.backup.restore(broken.inputStream(), "geheim123") } }
            assertTrue(result.exceptionOrNull().toString(), result.exceptionOrNull() is BrokenBackupException)
        }
        assertTrue(saved().isEmpty() && app.repository.folder.listFiles()!!.isEmpty())

        assertEquals(1, runBlocking { app.backup.restore(file.inputStream(), "geheim123") })
        val back = saved().single()
        assertEquals("Привет, schöner Tag", back.entry.text)
        assertEquals(1_000_000L, back.entry.createdAt)
        assertEquals(Mood.CALM, back.entry.mood)
        assertEquals(4200L, back.memos.single().durationMs)
        assertTrue(photo.contentEquals(app.repository.file(back.memos.single()).readBytes()))
        assertEquals(0, runBlocking { app.backup.restore(file.inputStream(), "geheim123") })
    }

    // Auf dem großen Test-Bildschirm kommen Dialoge mit Textfeld in Robolectric nie zur Ruhe, auch ohne Code dieser App.
    @Test
    @Config(qualifiers = "de-w320dp-h470dp-mdpi")
    fun `Sicherung ueber die Oberflaeche`() {
        runBlocking { app.repository.saveText(app.repository.create(), "Wichtig") }
        rule.onNodeWithContentDescription("Einstellungen").performClick()
        rule.onNodeWithText("Noch keine Sicherung").assertExists()
        rule.onNodeWithText("Sicherung erstellen").performScrollTo().performClick()
        rule.onNodeWithText("Weiter").assertIsNotEnabled()
        rule.onNodeWithText("Passwort").performTextInput("geheim123")
        rule.onNodeWithText("Passwort wiederholen").performScrollTo().performTextInput("geheim123")
                rule.onNodeWithText("Weiter").performClick()
        rule.waitForIdle()
        val request = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)

        val file = File(app.cacheDir, "ui.tagebuch")
        val uri = android.net.Uri.parse("content://test/ui.tagebuch")
        shadowOf(app.contentResolver).registerOutputStreamSupplier(uri) { file.outputStream() }
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { file.inputStream() }
        rule.runOnUiThread {
            shadowOf(rule.activity).receiveResult(request.intent, android.app.Activity.RESULT_OK, Intent().setData(uri))
        }
        // Der Ladebalken bewegt sich dauernd, deshalb hier nicht auf eine ruhige Oberfläche warten.
        waitFor(idleUi = false) { app.settings.lastBackup > 0 && model.backupState == DiaryViewModel.BackupState.IDLE }

        rule.onNodeWithText("Bitte warten", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Sicherung gespeichert").assertExists()

        runBlocking { app.repository.delete(saved().single().entry.id) }
        var wrong = false
        rule.runOnUiThread { model.restoreBackup(uri, "falsch123", { wrong = true }, {}) }
        waitFor(idleUi = false) { wrong && model.backupState == DiaryViewModel.BackupState.IDLE }
        var done = false
        rule.runOnUiThread { model.restoreBackup(uri, "geheim123", {}, { done = true }) }
        waitFor(idleUi = false) { done }
        assertEquals("Wichtig", saved().single().entry.text)
    }

    @Test
    fun `Dunkel und Hell lassen sich unabhaengig vom Handy waehlen`() {
        fun background() = (rule.activity.window.decorView.background as android.graphics.drawable.ColorDrawable).color
        fun lightIcons() = !androidx.core.view.WindowCompat
            .getInsetsController(rule.activity.window, rule.activity.window.decorView).isAppearanceLightStatusBars

        runBlocking { app.repository.saveText(app.repository.create(), "Heute war ein guter Tag.") }
        rule.onNodeWithContentDescription("Einstellungen").performClick()
        rule.onNodeWithText("Dunkel").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0xFF171614.toInt(), background())
        assertTrue(lightIcons())

        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        assertEquals(0xFF171614.toInt(), background())
        screenshot("6-dunkel")

        rule.onNodeWithText("Hell").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0xFFFBF7F0.toInt(), background())
        assertTrue(!lightIcons())
    }

    @Test
    fun `Eintraege aus Version 1 ueberstehen das Update`() {
        val path = app.getDatabasePath("alt.db").apply { parentFile!!.mkdirs() }
        val schema = File("schemas/com.example.sprach_tagebuch.data.DiaryDatabase/1.json").readText()
        val tables = org.json.JSONObject(schema).getJSONObject("database").getJSONArray("entities")
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null).use { old ->
            for (index in 0 until tables.length()) {
                val table = tables.getJSONObject(index)
                val name = table.getString("tableName")
                old.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                val indices = table.optJSONArray("indices") ?: continue
                for (i in 0 until indices.length()) {
                    old.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", name))
                }
            }
            old.execSQL("INSERT INTO entries (id, text, createdAt, updatedAt) VALUES (7, 'Alter Eintrag', 100, 200)")
            old.execSQL("INSERT INTO attachments (id, entryId, kind, fileName, durationMs) VALUES (1, 7, 'AUDIO', 'x.m4a', 5)")
            old.version = 1
        }
        val database = androidx.room.Room.databaseBuilder(app, DiaryDatabase::class.java, "alt.db")
            .addMigrations(DiaryDatabase.ADD_MOOD).build()
        val entry = runBlocking { database.dao().all() }.single()
        assertEquals("Alter Eintrag", entry.entry.text)
        assertEquals(200L, entry.entry.updatedAt)
        assertNull(entry.entry.mood)
        assertEquals("x.m4a", entry.memos.single().fileName)
        database.close()
    }

    @Test
    fun `Stimmung, Fotokarte, Kalender und Farben`() {
        val now = System.currentTimeMillis()
        val photo = File(app.cacheDir, "foto.png")
        Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888).apply {
            val paint = android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(0f, 0f, 0f, 800f, 0xFF7FB2D9.toInt(), 0xFFF2C38B.toInt(), android.graphics.Shader.TileMode.CLAMP)
            }
            Canvas(this).drawPaint(paint)
            photo.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val id = runBlocking {
            val old = app.repository.create(now - 3 * 24 * 60 * 60 * 1000L)
            app.repository.saveText(old, "Viel Stress in der Schule.")
            app.repository.saveMood(old, Mood.ANGRY)
            val id = app.repository.create(now)
            app.repository.saveText(id, "Spaziergang am See, die Sonne kam endlich raus.")
            app.repository.addImage(id, android.net.Uri.fromFile(photo))
            id
        }
        waitFor { rule.onAllNodes(hasText("Spaziergang", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Spaziergang", substring = true).performClick()
        waitFor { model.editor?.id == id }
        rule.onNodeWithContentDescription("Fröhlich").performClick()
        waitFor { saved().first { it.entry.id == id }.entry.mood == Mood.HAPPY }
        screenshot("7-stimmung")
        rule.onNodeWithContentDescription("Fröhlich").performClick()
        waitFor { saved().first { it.entry.id == id }.entry.mood == null }
        rule.onNodeWithContentDescription("Fröhlich").performClick()
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitFor { model.editor == null && saved().first { it.entry.id == id }.entry.mood == Mood.HAPPY }
        val until = System.nanoTime() + 1_000_000_000
        waitFor { System.nanoTime() > until }
        screenshot("8-karten")

        rule.onNodeWithContentDescription("Kalender").performClick()
        rule.onNodeWithText("Spaziergang", substring = true).assertExists()
        rule.runOnUiThread { model.chooseColorTheme(ColorTheme.SEA) }
        screenshot("9-kalender-meer")
        rule.onNodeWithContentDescription("Vorheriger Monat").performClick()
        rule.onNodeWithContentDescription("Nächster Monat").performClick()
        val old = java.time.LocalDate.now().minusDays(3)
        if (old.month != java.time.LocalDate.now().month) rule.onNodeWithContentDescription("Vorheriger Monat").performClick()
        val label = old.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG).withLocale(java.util.Locale.GERMAN))
        rule.onNodeWithContentDescription(label).performClick()
        rule.onNodeWithText("Viel Stress", substring = true).performClick()
        waitFor { model.editor != null }
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitFor { model.editor == null }
        // Kalender und gewählter Tag bleiben nach dem Lesen stehen.
        rule.onNodeWithText("Viel Stress", substring = true).assertExists()
        rule.onNodeWithContentDescription("Liste").performClick()
        rule.runOnUiThread { model.chooseColorTheme(ColorTheme.BERRY); model.chooseAppearance(com.example.sprach_tagebuch.data.Appearance.DARK) }
        screenshot("10-beere-dunkel")
    }

    @Test
    fun `Sprachwelle folgt der Stimme`() {
        rule.onNodeWithContentDescription("Sprechen").performClick()
        waitFor { model.dictation.state == Dictation.State.LISTENING }
        rule.runOnUiThread { recognizer().triggerOnRmsChanged(7f) }
        assertEquals(0.75f, model.dictation.level, 0.01f)
        rule.mainClock.advanceTimeBy(800)
        screenshot("11-welle")
        rule.runOnUiThread { model.close() }
        assertEquals(0f, model.dictation.level, 0f)
    }
}
