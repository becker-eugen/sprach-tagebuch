package com.example.sprach_tagebuch.text

import com.example.sprach_tagebuch.data.DiaryEntry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val linkPattern = Regex("""(?:https?://|www\.)[^\s<>"]+""", RegexOption.IGNORE_CASE)

fun findLinks(text: String): List<String> =
    linkPattern.findAll(text)
        .map { it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '»', '“', '”') }
        .distinct()
        .toList()

fun withScheme(link: String): String {
    val trimmed = link.trim()
    return if (trimmed.matches(Regex("^https?://.*", RegexOption.IGNORE_CASE))) trimmed else "https://$trimmed"
}

/** Neuer Text und die Cursor-Position dahinter. */
data class Insertion(val text: String, val cursor: Int)

/** Fügt Wörter an der Cursor-Stelle ein: mit Leerzeichen und, falls gewünscht, großem Satzanfang. */
fun insertWords(text: String, start: Int, end: Int, spoken: String, capitalize: Boolean): Insertion {
    val before = text.substring(0, start)
    val after = text.substring(end)
    val words = spoken.trim()
    if (words.isEmpty()) return Insertion(text, end)

    val previous = before.trimEnd().lastOrNull()
    val startsSentence = previous == null || previous in ".!?…" || before.endsWith("\n")
    val piece = buildString {
        if (before.isNotEmpty() && !before.last().isWhitespace()) append(' ')
        append(if (capitalize && startsSentence) words.replaceFirstChar { it.uppercaseChar() } else words)
        if (after.isNotEmpty() && !after.first().isWhitespace() && after.first() !in ".,;:!?") append(' ')
    }
    return Insertion(before + piece + after, before.length + piece.length)
}

fun filterEntries(entries: List<DiaryEntry>, query: String): List<DiaryEntry> {
    val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return entries.filter { entry ->
        val text = entry.entry.text.lowercase()
        !entry.isBlank && words.all { it in text }
    }
}

enum class Period(val days: Long?) { WEEK(7), MONTH(30), ALL(null) }

fun entriesIn(entries: List<DiaryEntry>, period: Period, now: Instant = Instant.now()): List<DiaryEntry> {
    val from = period.days?.let { now.minusSeconds(it * 24 * 60 * 60).toEpochMilli() } ?: Long.MIN_VALUE
    return entries.filter { !it.isBlank && it.entry.createdAt >= from }.sortedBy { it.entry.createdAt }
}

fun formatDate(millis: Long, locale: Locale, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
        .format(Instant.ofEpochMilli(millis).atZone(zone))

fun formatTime(millis: Long, locale: Locale, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        .format(Instant.ofEpochMilli(millis).atZone(zone))

fun localDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

fun formatDuration(millis: Long): String {
    val seconds = millis / 1000
    return "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
}

/** Baut die Textdatei. [attachmentNote] beschreibt Bilder und Memos, zum Beispiel „2 Bilder“. */
fun exportText(
    entries: List<DiaryEntry>,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
    attachmentNote: (DiaryEntry) -> String?,
): String = entries.joinToString("\n\n———\n\n") { item ->
    buildString {
        append(formatDate(item.entry.createdAt, locale, zone))
        append(", ")
        append(formatTime(item.entry.createdAt, locale, zone))
        if (item.entry.text.isNotBlank()) append("\n\n").append(item.entry.text.trim())
        attachmentNote(item)?.let { append("\n\n[").append(it).append(']') }
    }
} + "\n"

/** Die Tage eines Monats in ganzen Wochen; Lücken davor und danach sind null. */
fun monthDays(month: YearMonth, firstDayOfWeek: DayOfWeek): List<LocalDate?> {
    val before = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
    val days = List(before) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    return days + List((7 - days.size % 7) % 7) { null }
}

/** Ohne Land in der Spracheinstellung nähme Android immer Sonntag, auch für Deutsch und Russisch. */
fun firstDayOfWeek(locale: Locale, device: Locale = Locale.getDefault()): DayOfWeek = when {
    locale.country.isNotEmpty() -> WeekFields.of(locale).firstDayOfWeek
    locale.language == "de" || locale.language == "ru" || device.country.isEmpty() -> DayOfWeek.MONDAY
    else -> WeekFields.of(device).firstDayOfWeek
}
