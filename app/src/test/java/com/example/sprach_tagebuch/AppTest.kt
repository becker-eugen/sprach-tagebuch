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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.example.sprach_tagebuch.audio.Dictation
import com.example.sprach_tagebuch.data.BrokenBackupException
import com.example.sprach_tagebuch.data.ColorTheme
import com.example.sprach_tagebuch.data.DiaryDatabase
import com.example.sprach_tagebuch.data.Language
import com.example.sprach_tagebuch.data.Mood
import com.example.sprach_tagebuch.data.Place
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
        // Jeder Test hat eigene Ordner, FileProvider merkt sich aber die des ersten.
        val cache = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        (cache.get(null) as MutableMap<*, *>).clear()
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
        val screen = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        // Blätter und Dialoge liegen in eigenen Fenstern über dem Bildschirm.
        val windows = if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.view.inspector.WindowInspector.getGlobalWindowViews().filter { it.isShown }
        } else {
            listOf(screen)
        }
        rule.runOnUiThread {
            val canvas = Canvas(bitmap)
            windows.forEachIndexed { index, view ->
                if (index > 0) canvas.drawColor(0x66000000)
                canvas.save()
                canvas.translate((screen.width - view.width) / 2f, if (view.height < screen.height) (screen.height - view.height) / 2f else 0f)
                view.draw(canvas)
                canvas.restore()
            }
        }
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `tippen, speichern, wieder oeffnen, loeschen`() {
        waitFor { rule.onAllNodes(hasText("Noch keine Einträge")).fetchSemanticsNodes().isNotEmpty() }
        screenshot("1-leer")
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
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
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.runOnUiThread { model.close() }
        waitFor { saved().isEmpty() }
    }

    @Test
    fun `diktieren ueber mehrere Sprechpausen`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Diktieren").performClick()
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
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Diktieren").performClick()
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
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Audio").performClick()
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
        waitFor { rule.onAllNodes(hasContentDescription("Новая запись")).fetchSemanticsNodes().isNotEmpty() }
        screenshot("5-russisch")
        app.settings.appLanguage = null
    }

    @Test
    fun `Sicherung mit Anhaengen kommt vollstaendig zurueck`() {
        val photo = kotlin.random.Random(1).nextBytes(700_000)
        val film = kotlin.random.Random(2).nextBytes(900_000)
        val id = runBlocking {
            val id = app.repository.create(1_000_000)
            app.repository.saveText(id, "Привет, schöner Tag")
            val memo = app.repository.newAudioFile().apply { writeBytes(photo) }
            app.repository.addAudio(id, memo, 4200)
            app.repository.addVideo(id, File(app.cacheDir, "film.mp4").apply { writeBytes(film) })
            app.repository.saveMood(id, Mood.CALM)
            app.repository.saveTags(id, listOf("Familie", "Отпуск"))
            app.repository.savePlace(id, Place("Köln", 50.94, 6.96))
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
        assertEquals(listOf("Familie", "Отпуск"), back.entry.tags)
        assertEquals(Place("Köln", 50.94, 6.96), back.entry.place)
        assertEquals(4200L, back.memos.single().durationMs)
        assertTrue(photo.contentEquals(app.repository.file(back.memos.single()).readBytes()))
        assertTrue(film.contentEquals(app.repository.file(back.videos.single()).readBytes()))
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
            .addMigrations(DiaryDatabase.ADD_MOOD, DiaryDatabase.ADD_TAGS, DiaryDatabase.ADD_PLACE).build()
        val entry = runBlocking { database.dao().all() }.single()
        assertEquals("Alter Eintrag", entry.entry.text)
        assertEquals(200L, entry.entry.updatedAt)
        assertNull(entry.entry.mood)
        assertTrue(entry.entry.tags.isEmpty())
        assertNull(entry.entry.place)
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
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Diktieren").performClick()
        waitFor { model.dictation.state == Dictation.State.LISTENING }
        rule.runOnUiThread { recognizer().triggerOnRmsChanged(7f) }
        assertEquals(0.75f, model.dictation.level, 0.01f)
        rule.mainClock.advanceTimeBy(800)
        screenshot("11-welle")
        rule.runOnUiThread { model.close() }
        assertEquals(0f, model.dictation.level, 0f)
    }

    private val day = 24 * 60 * 60 * 1000L

    private fun write(text: String, at: Long, mood: Mood? = null, tags: List<String> = emptyList()) = runBlocking {
        val id = app.repository.create(at)
        app.repository.saveText(id, text)
        app.repository.saveMood(id, mood)
        app.repository.saveTags(id, tags)
        id
    }

    private fun shown(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun phoneHasPin(on: Boolean) =
        shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceSecure(on)

    @Test
    @Config(sdk = [28])
    fun `App-Sperre verdeckt alles und oeffnet erst nach der PIN`() {
        write("Geheimer Eintrag", System.currentTimeMillis())
        waitFor { shown("Geheimer") }
        rule.runOnUiThread { model.open(saved().single().entry.id) }
        waitFor { model.editor != null }

        // Ohne Displaysperre lässt sich die App-Sperre nicht einschalten.
        phoneHasPin(true)
        rule.runOnUiThread { model.startUnlocking(DiaryViewModel.Unlocking.TURN_ON); model.finishUnlocking(false) }
        assertTrue(!app.settings.appLock)
        rule.runOnUiThread { model.startUnlocking(DiaryViewModel.Unlocking.TURN_ON); model.finishUnlocking(true) }
        assertTrue(app.settings.appLock)
        rule.waitForIdle()
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        assertTrue(rule.activity.window.attributes.flags and secure != 0)

        // Drehen sperrt nicht, Verlassen schon.
        rule.activityRule.scenario.recreate()
        assertTrue(!model.locked)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        assertTrue(model.locked)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor { shown("Das Tagebuch ist gesperrt") }
        assertTrue(!shown("Geheimer"))
        screenshot("12-gesperrt")
        val question = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals("android.app.action.CONFIRM_DEVICE_CREDENTIAL", question.intent.action)

        rule.runOnUiThread {
            shadowOf(rule.activity).receiveResult(question.intent, android.app.Activity.RESULT_CANCELED, null)
        }
        rule.waitForIdle()
        assertTrue(model.locked)
        rule.onNodeWithText("Entsperren").performClick()
        val again = shadowOf(rule.activity).nextStartedActivityForResult
        rule.runOnUiThread {
            shadowOf(rule.activity).receiveResult(again.intent, android.app.Activity.RESULT_OK, null)
        }
        // Der offene Eintrag ist danach wieder da.
        waitFor { !model.locked && shown("Geheimer") }

        phoneHasPin(false)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        assertTrue("Ohne Displaysperre darf niemand ausgesperrt werden", !model.locked)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
    }

    @Test
    @Config(sdk = [28])
    fun `Foto-Auswahl sperrt nicht, Neustart der App schon`() {
        phoneHasPin(true)
        rule.runOnUiThread {
            model.startUnlocking(DiaryViewModel.Unlocking.TURN_ON)
            model.finishUnlocking(true)
            @Suppress("DEPRECATION")
            rule.activity.startActivityForResult(Intent(Intent.ACTION_GET_CONTENT), 5)
        }
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        assertTrue(!model.locked)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        assertTrue(!model.locked)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        assertTrue(model.locked)
        assertTrue(DiaryViewModel(app, androidx.lifecycle.SavedStateHandle()).locked)
    }

    @Test
    fun `Fingerabdruck-Abfrage auf neuen Handys`() {
        write("Geheimer Eintrag", System.currentTimeMillis())
        phoneHasPin(true)
        rule.runOnUiThread { model.startUnlocking(DiaryViewModel.Unlocking.TURN_ON); model.finishUnlocking(true) }
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor { shown("Entsperren") }
        assertTrue(!shown("Geheimer"))
        rule.onNodeWithText("Entsperren").performClick()
        rule.waitForIdle()
        assertTrue(model.locked)
    }

    @Test
    fun `Einstellungen zeigen Sperre und Erinnerung`() {
        rule.onNodeWithContentDescription("Einstellungen").performClick()
        rule.onNodeWithText("Mit Fingerabdruck, Gesicht oder PIN").performScrollTo()
        screenshot("13-einstellungen")
        rule.onNodeWithText("Mit Fingerabdruck, Gesicht oder PIN").performClick()
        waitFor { shown("Richte zuerst") }
        assertTrue(!app.settings.appLock)
    }

    @Test
    fun `Erinnerung kommt taeglich und laesst sich ausschalten`() {
        val alarms = shadowOf(app.getSystemService(android.app.AlarmManager::class.java))
        val notifications = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        assertTrue(alarms.scheduledAlarms.isEmpty())
        rule.runOnUiThread { model.changeReminder(true, 21 * 60 + 15) }
        val at = java.time.Instant.ofEpochMilli(alarms.scheduledAlarms.single().triggerAtMs).atZone(java.time.ZoneId.systemDefault())
        assertEquals(java.time.LocalTime.of(21, 15), at.toLocalTime())

        ReminderReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(0, notifications.size())
        assertEquals(1, alarms.scheduledAlarms.size)
        ReminderReceiver().onReceive(app, Intent(Reminder.ACTION))
        assertEquals(1, notifications.size())
        assertEquals("Zeit für dein Tagebuch", shadowOf(notifications.allNotifications.single()).contentTitle)
        assertEquals(1, alarms.scheduledAlarms.size)

        rule.runOnUiThread { model.changeReminder(false) }
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun `Widget startet ein neues Diktat und behaelt den offenen Eintrag`() {
        val widgets = shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
        val id = widgets.createWidget(DictateWidget::class.java, R.layout.widget_dictate)
        val view = widgets.getViewFor(id)
        assertEquals("Sprechen", view.findViewById<android.widget.TextView>(R.id.label).text)
        view.findViewById<android.view.View>(R.id.button).performClick()
        val intent = shadowOf(app as Application).nextStartedActivity
        assertEquals(MainActivity.ACTION_DICTATE, intent.action)

        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        val first = model.editor!!.id
        rule.onNode(hasSetTextAction()).performTextInput("Angefangen")
        rule.runOnUiThread { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent) }
        waitFor { model.editor != null && model.editor!!.id != first && model.dictation.state == Dictation.State.LISTENING }
        assertEquals("Angefangen", saved().first { it.entry.id == first }.entry.text)
        rule.runOnUiThread { model.close() }
        waitFor { saved().size == 1 }
    }

    @Test
    fun `Schlagwoerter filtern die Liste`() {
        val now = System.currentTimeMillis()
        val trip = write("Am Meer gewesen", now, Mood.HAPPY, listOf("Urlaub", "Familie"))
        write("Lange Besprechung", now - day, Mood.THOUGHTFUL, listOf("Arbeit"))
        waitFor { shown("Am Meer") }
        rule.onNodeWithText("Arbeit").performClick()
        waitFor { !shown("Am Meer") }
        assertTrue(shown("Lange Besprechung"))
        rule.onNodeWithText("Arbeit").performClick()
        waitFor { shown("Am Meer") }
        screenshot("14-schlagwoerter")

        rule.onNodeWithText("Am Meer", substring = true).performClick()
        waitFor { model.editor?.id == trip }
        screenshot("15-eintrag")
        rule.onNodeWithContentDescription("Familie entfernen", useUnmergedTree = true).performClick()
        waitFor { saved().first { it.entry.id == trip }.entry.tags == listOf("Urlaub") }
    }

    @Test
    @Config(qualifiers = "de-w320dp-h470dp-mdpi")
    fun `Schlagwort ueber den Dialog hinzufuegen`() {
        write("Alt", System.currentTimeMillis() - day, tags = listOf("Arbeit"))
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Schlagwort").performClick()
        rule.onNode(hasSetTextAction() and hasText("Schlagwort")).performTextInput("#arbeit")
        rule.onNodeWithText("Hinzufügen").performClick()
        waitFor { model.editor?.tags == listOf("Arbeit") }
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitFor { saved().size == 2 && saved().all { it.entry.tags == listOf("Arbeit") } }
    }

    @Test
    fun `Rueckblick, Sicherungshinweis und Stimmungsverlauf`() {
        val today = java.time.LocalDate.now()
        fun at(date: java.time.LocalDate) = date.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val old = write("Erster Schnee und heißer Kakao", at(today.minusYears(1)), Mood.HAPPY)
        write("Ruhiger Tag", at(today), Mood.CALM)
        write("Noch ein ruhiger Tag", at(today), Mood.CALM)
        write("Viel geschafft", at(today), Mood.HAPPY)
        waitFor { shown("Heute vor einem Jahr") && shown("Zeit für eine Sicherung") }
        screenshot("16-rueckblick")
        rule.onNodeWithText("Später").performClick()
        waitFor { !shown("Zeit für eine Sicherung") }
        rule.onNodeWithText("Heute vor einem Jahr").performClick()
        waitFor { model.editor?.id == old }
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitFor { model.editor == null }
        rule.onNodeWithContentDescription("Kalender").performClick()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(hasText("Stimmung im Monat"))
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performTouchInput { swipeUp() }
        rule.onNodeWithText("Stimmung im Monat").assertIsDisplayed()
        screenshot("17-stimmungsverlauf")
    }

    @Test
    @Config(shadows = [PdfPages::class])
    fun `PDF mit Text und Bildern`() {
        val photo = File(app.cacheDir, "foto.png")
        Bitmap.createBitmap(1600, 1000, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawPaint(android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(0f, 0f, 0f, 1000f, 0xFF7FB2D9.toInt(), 0xFFF2C38B.toInt(), android.graphics.Shader.TileMode.CLAMP)
            })
            photo.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val now = System.currentTimeMillis()
        val id = write("Am Meer gewesen. Сегодня было тепло.", now, Mood.HAPPY, listOf("Urlaub"))
        runBlocking { app.repository.addImage(id, android.net.Uri.fromFile(photo)) }
        write("Ein sehr langer Tag. ".repeat(600), now - 1000)
        val file = File(app.cacheDir, "tagebuch.pdf")
        val uri = android.net.Uri.parse("content://test/tagebuch.pdf")
        shadowOf(app.contentResolver).registerOutputStreamSupplier(uri) { file.outputStream() }
        rule.runOnUiThread { model.savePdf(uri, "Tagebuch Test", saved().sortedBy { it.entry.createdAt }, true) }
        waitFor { model.message == R.string.pdf_saved || shown("PDF gespeichert") }
        assertEquals("fertig", file.readText())
        assertTrue("${PdfPages.pages.size} Seiten", PdfPages.pages.size in 4..12)
        PdfPages.pages.forEachIndexed { index, page ->
            File("build/screenshots/pdf-${index + 1}.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        rule.onNodeWithContentDescription("Export und KI").performClick()
        rule.onNodeWithText("Als PDF speichern").performScrollTo()
        screenshot("18-export")
        rule.onNodeWithText("Als PDF speichern").performClick()
        rule.waitForIdle()
        val request = shadowOf(rule.activity).nextStartedActivityForResult.intent
        assertEquals("application/pdf", request.type)
        assertEquals("Tagebuch-${java.time.YearMonth.now()}.pdf", request.getStringExtra(Intent.EXTRA_TITLE))
    }

    @Test
    @Config(qualifiers = "de-w320dp-h470dp-mdpi")
    fun `Diktiersprachen hinzufuegen und entfernen`() {
        // Bis Version 3.0 war nur das Kürzel gespeichert.
        app.getSharedPreferences("settings", 0).edit().putString("speech_language", "ru").commit()
        assertEquals("ru-RU", app.settings.speechLanguage.tag)

        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("DE").performClick()
        rule.onNodeWithText("Sprache hinzufügen").performClick()
        rule.onNode(hasSetTextAction() and hasText("Sprache suchen")).performTextInput("franz")
        rule.onNodeWithText("Französisch (Frankreich)").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("FR").assertIsDisplayed()
        assertEquals("fr-FR", app.settings.speechLanguage.tag)

        rule.onNodeWithText("Diktieren").performClick()
        waitFor { model.dictation.state == Dictation.State.LISTENING }
        assertEquals("fr-FR", recognizer().lastRecognizerIntent.getStringExtra("android.speech.extra.LANGUAGE"))

        rule.onNodeWithText("FR").performClick()
        rule.onNodeWithText("Sprache entfernen").performClick()
        repeat(3) { rule.onAllNodes(hasText("Entfernen"))[0].performClick(); rule.waitForIdle() }
        // Die letzte Sprache bleibt immer da.
        rule.onNodeWithText("Entfernen").assertDoesNotExist()
        rule.onNodeWithText("Fertig").performClick()
        assertEquals(listOf("fr-FR"), app.settings.speechLanguages.map { it.tag })
        rule.runOnUiThread { model.removeSpeechLanguage(model.speechLanguage) }
        assertEquals("fr-FR", model.speechLanguage.tag)
    }

    @Test
    fun `Sprachmenue zeigt die Auswahl`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.runOnUiThread { model.addSpeechLanguage(com.example.sprach_tagebuch.data.SpeechLanguage("fr-FR")) }
        rule.onNodeWithText("FR").performClick()
        rule.onNodeWithText("Sprache hinzufügen").assertIsDisplayed()
        rule.onNodeWithText("Français").assertIsDisplayed()
        screenshot("19-sprachmenue")
        rule.runOnUiThread { model.removeSpeechLanguage(model.speechLanguage) }
        assertEquals("de-DE", model.speechLanguage.tag)
    }

    @Test
    fun `Neuer Eintrag wartet mit dem Diktat auf die Sprachwahl`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        assertEquals(Dictation.State.OFF, model.dictation.state)
        screenshot("20-neuer-eintrag")
        rule.runOnUiThread { model.chooseSpeechLanguage(com.example.sprach_tagebuch.data.SpeechLanguage("ru-RU")) }
        rule.onNodeWithText("Diktieren").performClick()
        waitFor { model.dictation.state == Dictation.State.LISTENING }
        assertEquals("ru-RU", recognizer().lastRecognizerIntent.getStringExtra("android.speech.extra.LANGUAGE"))
        rule.runOnUiThread { model.close() }
    }

    @Test
    fun `Foto aus der Kamera landet im Eintrag`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        screenshot("21-kamera")
        val folder = File(app.cacheDir, "camera")

        // Abgebrochen: nichts kommt dazu, nichts bleibt liegen.
        rule.onNodeWithText("Kamera").performClick()
        rule.onNodeWithText("Foto").performClick()
        val cancelled = shadowOf(rule.activity).nextStartedActivityForResult.intent
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(cancelled, android.app.Activity.RESULT_CANCELED, null) }
        waitFor { folder.listFiles()!!.isEmpty() }
        assertTrue(saved().single().images.isEmpty())

        rule.onNodeWithText("Kamera").performClick()
        rule.onNodeWithText("Foto").performClick()
        val request = shadowOf(rule.activity).nextStartedActivityForResult.intent
        assertEquals(android.provider.MediaStore.ACTION_IMAGE_CAPTURE, request.action)
        @Suppress("DEPRECATION")
        val target = request.getParcelableExtra<android.net.Uri>(android.provider.MediaStore.EXTRA_OUTPUT)!!
        assertEquals("content", target.scheme)
        val photo = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        File(folder, target.lastPathSegment!!).outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(request, android.app.Activity.RESULT_OK, null) }
        waitFor { saved().single().images.size == 1 && folder.listFiles()!!.isEmpty() }
        assertTrue(app.repository.file(saved().single().images.single()).length() > 0)
    }

    @Test
    fun `Foto geht nicht verloren, wenn Android die App waehrend der Aufnahme beendet`() {
        val id = write("Ausflug", System.currentTimeMillis())
        val file = File(app.cacheDir, "camera/x.jpg").apply { parentFile!!.mkdirs() }
        file.outputStream().use { Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val state = androidx.lifecycle.SavedStateHandle(mapOf("open_id" to id, "capture_entry" to id, "capture_file" to file.path))
        rule.runOnUiThread { DiaryViewModel(app, state).finishCapture(true) }
        waitFor { saved().single().images.size == 1 }
    }

    @Test
    @Config(qualifiers = "de-w360dp-h700dp-xhdpi")
    fun `Werkzeugleiste passt auf schmale Handys`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Link").assertIsDisplayed()
        screenshot("22-schmal")
    }

    @Test
    fun `Video aus der Kamera landet im Eintrag und laesst sich ansehen und loeschen`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Kamera").performClick()
        rule.onNodeWithText("Video").assertIsDisplayed()
        screenshot("23-foto-oder-video")
        rule.onNodeWithText("Video").performClick()
        val request = shadowOf(rule.activity).nextStartedActivityForResult.intent
        assertEquals(android.provider.MediaStore.ACTION_VIDEO_CAPTURE, request.action)
        @Suppress("DEPRECATION")
        val target = request.getParcelableExtra<android.net.Uri>(android.provider.MediaStore.EXTRA_OUTPUT)!!
        val folder = File(app.cacheDir, "camera")
        File(folder, target.lastPathSegment!!).writeText("film")
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(request, android.app.Activity.RESULT_OK, null) }
        waitFor { saved().single().videos.size == 1 && folder.listFiles()!!.isEmpty() }
        val file = app.repository.file(saved().single().videos.single())
        assertEquals("film", file.readText())

        waitFor { rule.onAllNodes(hasContentDescription("Video")).fetchSemanticsNodes().isNotEmpty() }
        screenshot("24-video-im-eintrag")
        rule.onNodeWithContentDescription("Video").performClick()
        rule.onNodeWithContentDescription("Stelle im Video").assertIsDisplayed()
        screenshot("25-video-ansehen")
        rule.onAllNodes(hasContentDescription("Löschen"))[1].performClick()
        rule.onNodeWithText("Video löschen?").assertIsDisplayed()
        rule.onNodeWithText("Löschen").performClick()
        waitFor { saved().single().videos.isEmpty() && !file.exists() }

        // Ein Video ohne Inhalt wird gemeldet und nicht behalten.
        rule.runOnUiThread { model.newCapture(true); model.finishCapture(true) }
        waitFor { shown("Das Video konnte nicht eingefügt werden.") }
        assertTrue(saved().single().videos.isEmpty())
    }

    @Test
    fun `Liste zeigt ein Video, wenn es kein Foto gibt`() {
        val id = write("Am See", System.currentTimeMillis())
        runBlocking { app.repository.addVideo(id, File(app.cacheDir, "v.mp4").apply { writeText("film") }) }
        waitFor { shown("1 Video") }
        rule.onNodeWithContentDescription("Video", useUnmergedTree = true).assertExists()
        screenshot("26-liste-video")
    }

    private fun locationManager() = shadowOf(app.getSystemService(android.location.LocationManager::class.java))

    private fun phoneIsAt(latitude: Double, longitude: Double) {
        rule.runOnUiThread {
            locationManager().simulateLocation(
                android.location.Location("network").apply {
                    this.latitude = latitude
                    this.longitude = longitude
                    accuracy = 20f
                    time = System.currentTimeMillis()
                    elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
                },
            )
        }
    }

    // Kleiner Bildschirm wegen des Textfelds im Dialog, siehe oben.
    @Test
    @Config(qualifiers = "de-w320dp-h470dp-mdpi")
    fun `Standort hinzufuegen, umbenennen, finden, auf der Karte zeigen und entfernen`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        val german = java.util.Locale.GERMAN

        locationManager().setLocationEnabled(false)
        rule.runOnUiThread { model.findPlace(german) }
        assertEquals(R.string.error_location_off, model.message)
        locationManager().setLocationEnabled(true)
        locationManager().setProviderEnabled("network", true)

        shadowOf(app as Application).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        rule.onNodeWithText("Standort").performClick()
        waitFor { model.searchingPlaceFor != null }
        rule.onNodeWithText("Standort wird gesucht …").assertExists()
        phoneIsAt(50.9413, 6.9583)
        waitFor { model.editor?.place != null }
        // Ohne Ortsnamen vom Handy bleiben die Koordinaten stehen.
        assertEquals("50.9413, 6.9583", model.editor!!.place!!.name)

        rule.onNodeWithText("50.9413, 6.9583").performClick()
        rule.onNodeWithText("Auf der Karte zeigen").performClick()
        assertEquals("geo:50.9413,6.9583?q=50.9413%2C6.9583(50.9413%2C%206.9583)", shadowOf(rule.activity).nextStartedActivity.dataString)
        rule.onNode(hasSetTextAction() and hasText("50.9413, 6.9583")).performTextReplacement("Am Dom")
        screenshot("27-standort-dialog")
        rule.onNodeWithText("Speichern").performClick()
        waitFor { saved().single().entry.place == Place("Am Dom", 50.9413, 6.9583) }

        // Ein Eintrag nur mit Standort bleibt erhalten und lässt sich über den Ort finden.
        rule.runOnUiThread { model.close() }
        waitFor { shown("Am Dom") }
        assertEquals(1, com.example.sprach_tagebuch.text.filterEntries(saved(), "dom").size)
        rule.runOnUiThread { model.open(saved().single().entry.id) }
        waitFor { model.editor != null }
        rule.onNodeWithText("Am Dom").performClick()
        rule.onNodeWithText("Standort entfernen").performClick()
        waitFor { saved().single().entry.place == null }
    }

    @Test
    fun `Standort bekommt den Ortsnamen und landet auch im geschlossenen Eintrag`() {
        val address = android.location.Address(java.util.Locale.GERMAN).apply { subLocality = "Deutz"; locality = "Köln" }
        assertEquals("Deutz, Köln", com.example.sprach_tagebuch.data.placeName(address))
        assertEquals("Köln", com.example.sprach_tagebuch.data.placeName(address.apply { subLocality = "Köln" }))

        val id = write("Am Rhein", System.currentTimeMillis())
        locationManager().setLocationEnabled(true)
        locationManager().setProviderEnabled("network", true)
        shadowOf(app as Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        rule.runOnUiThread { model.open(id) }
        waitFor { model.editor != null }
        screenshot("28-standort-knopf")
        rule.runOnUiThread { model.findPlace(java.util.Locale.GERMAN); model.close() }
        phoneIsAt(50.9, 6.9)
        waitFor { saved().single().entry.place != null }
        runBlocking { app.repository.savePlace(id, Place("Deutz, Köln", 50.9, 6.9)) }
        waitFor { shown("Deutz, Köln") }
        screenshot("29-standort-liste")
        rule.runOnUiThread { model.open(id) }
        waitFor { model.editor?.place != null }
        screenshot("30-standort-eintrag")
    }

    @Test
    fun `Abgelehnter Standort wird erklaert`() {
        rule.onNodeWithContentDescription("Neuer Eintrag").performClick()
        waitFor { model.editor != null }
        rule.onNodeWithText("Standort").performClick()
        val request = shadowOf(rule.activity).lastRequestedPermission
        rule.runOnUiThread {
            rule.activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, IntArray(2) { -1 })
        }
        waitFor { shown("Ohne Standort-Zugriff") }
        assertNull(model.searchingPlaceFor)
    }

    @Test
    @Config(shadows = [PdfPages::class])
    fun `An die KI gehen auf Wunsch auch Bilder und Standbilder aus Videos`() {
        val id = write("Am Meer gewesen", System.currentTimeMillis(), Mood.HAPPY)
        val photo = File(app.cacheDir, "foto.png")
        Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFFD9773F.toInt())
            photo.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        runBlocking {
            app.repository.addImage(id, android.net.Uri.fromFile(photo))
            app.repository.addVideo(id, File(app.cacheDir, "v.mp4").apply { writeText("film") })
        }
        waitFor { shown("1 Video") }
        val still = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2F6FD9.toInt()) }
        val film = app.repository.file(saved().single().videos.single()).path
        org.robolectric.shadows.ShadowMediaMetadataRetriever.addFrame(film, 0, still)
        org.robolectric.shadows.ShadowMediaMetadataRetriever.addScaledFrame(
            org.robolectric.shadows.util.DataSource.toDataSource(film), 0, 1200, 1200, still,
        )

        // Ohne den Schalter bleibt es beim Text.
        rule.onNodeWithContentDescription("Export und KI").performClick()
        rule.onNodeWithText("Zur Zusammenfassung an eine KI senden").performClick()
        rule.waitForIdle()
        assertEquals("text/plain", sentToAi().type)

        android.webkit.MimeTypeMap.getSingleton().let {
            shadowOf(it).addExtensionMimeTypeMapping("pdf", "application/pdf")
            shadowOf(it).addExtensionMimeTypeMapping("mp4", "video/mp4")
        }
        rule.onNodeWithContentDescription("Export und KI").performClick()
        rule.onNodeWithText("Bilder mitsenden").performClick()
        screenshot("31-ki-mit-bildern")
        rule.onNodeWithText("Zur Zusammenfassung an eine KI senden").performClick()
        var next: Intent? = null
        waitFor { next = next ?: shadowOf(rule.activity).nextStartedActivity; next != null }
        @Suppress("DEPRECATION")
        val sent = next!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("application/pdf", sent.type)
        assertTrue(sent.getStringExtra(Intent.EXTRA_TEXT)!!.startsWith("Bitte fasse"))
        @Suppress("DEPRECATION")
        val stream = sent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("fertig", app.contentResolver.openInputStream(stream)!!.use { it.readBytes().decodeToString() })
        PdfPages.pages.forEachIndexed { index, page ->
            File("build/screenshots/ki-pdf-${index + 1}.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val colors = PdfPages.pages.flatMap { page -> (0 until page.height).map { page.getPixel(80, it) } }
        assertTrue("Foto fehlt", colors.any { android.graphics.Color.red(it) > 200 && android.graphics.Color.blue(it) < 90 })
        assertTrue("Standbild fehlt", colors.any { android.graphics.Color.blue(it) > 200 && android.graphics.Color.red(it) < 70 })
        assertTrue(app.settings.aiPictures)

        // Mit dem zweiten Schalter gehen die Videos als eigene Dateien mit.
        waitFor { !shown("Zeitraum") }
        rule.onNodeWithContentDescription("Export und KI").performClick()
        rule.onNodeWithText("Ganze Videos mitsenden").performClick()
        screenshot("32-ki-mit-videos")
        rule.onNodeWithText("Zur Zusammenfassung an eine KI senden").performScrollTo().performClick()
        next = null
        waitFor { next = next ?: shadowOf(rule.activity).nextStartedActivity; next != null }
        @Suppress("DEPRECATION")
        val several = next!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, several.action)
        @Suppress("DEPRECATION")
        val files = several.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!
        assertEquals(listOf("application/pdf", "video/mp4"), files.map { app.contentResolver.getType(it) })
        assertEquals(2, several.clipData!!.itemCount)
        // Das Foto bleibt in der PDF-Datei, Standbilder braucht es neben dem ganzen Video nicht.
        val inPdf = PdfPages.pages.flatMap { page -> (0 until page.height).map { page.getPixel(80, it) } }
        PdfPages.pages.first().let { page ->
            File("build/screenshots/ki-pdf-ohne.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertTrue(inPdf.any { android.graphics.Color.red(it) > 200 && android.graphics.Color.blue(it) < 90 })
        assertTrue(inPdf.none { android.graphics.Color.blue(it) > 200 && android.graphics.Color.red(it) < 70 })
        assertEquals("film", app.contentResolver.openInputStream(files[1])!!.use { it.readBytes().decodeToString() })
        val name = app.contentResolver.query(files[1], null, null, null, null)!!.use {
            it.moveToFirst()
            it.getString(it.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME))
        }
        assertTrue(name, name.matches(Regex("Video \\d{4}-\\d\\d-\\d\\d \\d\\d-\\d\\d \\(1\\)\\.mp4")))
    }

    @Suppress("DEPRECATION")
    private fun sentToAi() = shadowOf(rule.activity).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!

    @Test
    fun `Standbilder verteilen sich ueber das Video`() {
        assertEquals(listOf(0L), com.example.sprach_tagebuch.data.frameTimes(0, 3))
        assertEquals(listOf(400L), com.example.sprach_tagebuch.data.frameTimes(800, 3))
        assertEquals(listOf(10_000L, 30_000L, 50_000L), com.example.sprach_tagebuch.data.frameTimes(60_000, 3))
    }
}
