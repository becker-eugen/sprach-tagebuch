package com.example.sprach_tagebuch.data

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import java.util.Locale

/** Sprachen der App. [speechTag] ist die passende Diktiersprache. */
enum class Language(val code: String, val speechTag: String, val label: String) {
    GERMAN("de", "de-DE", "Deutsch"),
    ENGLISH("en", "en-US", "English"),
    RUSSIAN("ru", "ru-RU", "Русский");

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code }
    }
}

/** Helles oder dunkles Aussehen. */
enum class Appearance { SYSTEM, LIGHT, DARK }

enum class ColorTheme { FOREST, SEA, BERRY, SAND }

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** null bedeutet: wie auf dem Handy eingestellt. */
    var appLanguage: Language?
        get() = Language.of(prefs.getString("app_language", null))
        set(value) = prefs.edit { putString("app_language", value?.code) }

    var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == prefs.getString("appearance", null) } ?: Appearance.SYSTEM
        set(value) = prefs.edit { putString("appearance", value.name) }

    var colorTheme: ColorTheme
        get() = ColorTheme.entries.firstOrNull { it.name == prefs.getString("color_theme", null) } ?: ColorTheme.FOREST
        set(value) = prefs.edit { putString("color_theme", value.name) }

    /** Die Diktiersprachen im Menü, nie leer. */
    var speechLanguages: List<SpeechLanguage>
        get() = prefs.getString("speech_languages", null)?.split(",")?.mapNotNull(SpeechLanguage::of)
            ?.ifEmpty { null } ?: SpeechLanguage.DEFAULT
        set(value) = prefs.edit { putString("speech_languages", value.joinToString(",") { it.tag }) }

    /** Die zuletzt gewählte Diktiersprache. Bis Version 3.0 stand hier nur das Kürzel, zum Beispiel „de“. */
    var speechLanguage: SpeechLanguage
        get() {
            val saved = prefs.getString("speech_language", null)
            val present = speechLanguages
            val wanted = Language.of(saved)?.speechTag
                ?: saved
                ?: (appLanguage ?: Language.of(Locale.getDefault().language) ?: Language.ENGLISH).speechTag
            return present.firstOrNull { it.tag == wanted } ?: present.first()
        }
        set(value) = prefs.edit { putString("speech_language", value.tag) }

    /** Zeitpunkt der letzten gelungenen Sicherung, 0 wenn es noch keine gibt. */
    var lastBackup: Long
        get() = prefs.getLong("last_backup", 0)
        set(value) = prefs.edit { putLong("last_backup", value) }

    /** Bis zu diesem Zeitpunkt bleibt der Hinweis auf eine fehlende Sicherung ausgeblendet. */
    var backupHintHiddenUntil: Long
        get() = prefs.getLong("backup_hint_hidden_until", 0)
        set(value) = prefs.edit { putLong("backup_hint_hidden_until", value) }

    /** Ob beim Senden an eine KI auch Bilder mitgehen. Anfangs aus, weil sie das Handy verlassen. */
    var aiPictures: Boolean
        get() = prefs.getBoolean("ai_pictures", false)
        set(value) = prefs.edit { putBoolean("ai_pictures", value) }

    /** Ob zusätzlich die ganzen Videos mitgehen. Das können nur manche KI-Apps, etwa Gemini. */
    var aiVideos: Boolean
        get() = prefs.getBoolean("ai_videos", false)
        set(value) = prefs.edit { putBoolean("ai_videos", value) }

    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(value) = prefs.edit { putBoolean("app_lock", value) }

    var reminderOn: Boolean
        get() = prefs.getBoolean("reminder_on", false)
        set(value) = prefs.edit { putBoolean("reminder_on", value) }

    /** Uhrzeit der Erinnerung in Minuten seit Mitternacht. */
    var reminderMinutes: Int
        get() = prefs.getInt("reminder_minutes", 20 * 60)
        set(value) = prefs.edit { putInt("reminder_minutes", value) }

    /** Liefert einen Context in der gewählten App-Sprache; funktioniert ab Android 8. */
    fun localized(base: Context): Context {
        val language = appLanguage ?: return base
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(language.code))
        return base.createConfigurationContext(config)
    }
}
