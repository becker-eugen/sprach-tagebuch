package com.example.sprach_tagebuch.data

import java.util.Locale

/** Eine Sprache zum Diktieren. [tag] geht an die Spracherkennung, zum Beispiel „fr-FR“. */
data class SpeechLanguage(val tag: String) {
    private val locale: Locale get() = Locale.forLanguageTag(tag)

    /** Kurzform für den Knopf neben dem Mikrofon. */
    val code: String get() = locale.language.uppercase()

    /** Name in der Sprache [display]; das Land steht nur dabei, wenn es in [among] mehrere Varianten gibt. */
    fun name(display: Locale = locale, among: List<SpeechLanguage> = ALL): String {
        val hasVariants = among.count { it.locale.language == locale.language } > 1
        val name = locale.getDisplayLanguage(display).replaceFirstChar { it.titlecase(display) }
        return if (hasVariants) "$name (${locale.getDisplayCountry(display)})" else name
    }

    companion object {
        val DEFAULT = Language.entries.map { SpeechLanguage(it.speechTag) }

        /** Auswahl zum Hinzufügen. Was davon wirklich geht, entscheidet die Spracherkennung des Handys. */
        val ALL = listOf(
            "af-ZA", "ar-EG", "ar-SA", "bg-BG", "bn-BD", "ca-ES", "cs-CZ", "da-DK", "de-AT", "de-CH", "de-DE",
            "el-GR", "en-AU", "en-GB", "en-IN", "en-US", "es-ES", "es-MX", "es-US", "et-EE", "eu-ES", "fa-IR",
            "fi-FI", "fil-PH", "fr-BE", "fr-CA", "fr-CH", "fr-FR", "gl-ES", "he-IL", "hi-IN", "hr-HR", "hu-HU",
            "hy-AM", "id-ID", "is-IS", "it-IT", "ja-JP", "ka-GE", "kk-KZ", "ko-KR", "lt-LT", "lv-LV", "ms-MY",
            "nb-NO", "nl-BE", "nl-NL", "pl-PL", "pt-BR", "pt-PT", "ro-RO", "ru-RU", "sk-SK", "sl-SI", "sq-AL",
            "sr-RS", "sv-SE", "sw-KE", "ta-IN", "th-TH", "tr-TR", "uk-UA", "ur-PK", "uz-UZ", "vi-VN",
            "zh-CN", "zh-TW",
        ).map(::SpeechLanguage)

        fun of(tag: String) = ALL.firstOrNull { it.tag == tag }

        /** Sprachen, die noch fehlen und zur Eingabe passen, nach Namen sortiert. */
        fun toAdd(present: List<SpeechLanguage>, query: String, display: Locale): List<SpeechLanguage> =
            (ALL - present.toSet())
                .filter { it.name(display).contains(query.trim(), true) || it.name().contains(query.trim(), true) }
                .sortedWith(compareBy(java.text.Collator.getInstance(display)) { it.name(display) })
    }
}
