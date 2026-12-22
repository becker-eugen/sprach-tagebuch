package com.example.sprach_tagebuch.text

import com.example.sprach_tagebuch.data.Attachment
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.Mood
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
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

fun filterEntries(entries: List<DiaryEntry>, query: String, tag: String? = null): List<DiaryEntry> {
    val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return entries.filter { entry ->
        val text = (listOf(entry.entry.text, entry.entry.place?.name.orEmpty()) + entry.entry.tags).joinToString("\n").lowercase()
        !entry.isBlank && (tag == null || tag in entry.entry.tags) && words.all { it in text }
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

/** Die neuesten Videos mit lesbaren Dateinamen, damit die KI sie den Einträgen zuordnen kann. */
fun videosToSend(
    entries: List<DiaryEntry>,
    max: Int,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Pair<Attachment, String>> = entries.sortedBy { it.entry.createdAt }.flatMap { item ->
    val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm").format(Instant.ofEpochMilli(item.entry.createdAt).atZone(zone))
    item.videos.mapIndexed { index, video -> video to "Video $time (${index + 1}).mp4" }
}.takeLast(max)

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

private const val MAX_TAG_LENGTH = 30

/** Fügt ein Schlagwort hinzu. Gibt es das Wort schon in [known], gilt dessen Schreibweise. */
fun addTag(tags: List<String>, input: String, known: List<String> = emptyList()): List<String> {
    val word = input.trim().trimStart('#').replace(Regex("\\s+"), " ").trim().take(MAX_TAG_LENGTH).trim()
    if (word.isEmpty() || tags.any { it.equals(word, ignoreCase = true) }) return tags
    return tags + (known.firstOrNull { it.equals(word, ignoreCase = true) } ?: word)
}

/** Alle Schlagwörter, die häufigsten zuerst. */
fun allTags(entries: List<DiaryEntry>): List<String> =
    entries.flatMap { it.entry.tags }.groupingBy { it }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
        .map { it.key }

/** Ein alter Eintrag vom heutigen Kalendertag. [years] ist 0, wenn er genau einen Monat alt ist. */
data class LookBack(val years: Int, val entry: DiaryEntry)

fun lookBack(entries: List<DiaryEntry>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<LookBack> =
    entries.filter { !it.isBlank }.mapNotNull { item ->
        val date = localDate(item.entry.createdAt, zone)
        val years = today.year - date.year
        when {
            years > 0 && date == today.minusYears(years.toLong()) -> LookBack(years, item)
            date == today.minusMonths(1) -> LookBack(0, item)
            else -> null
        }
    }

fun moodCounts(entries: List<DiaryEntry>, month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): Map<Mood, Int> =
    entries.filter { YearMonth.from(localDate(it.entry.createdAt, zone)) == month }
        .mapNotNull { it.entry.mood }.groupingBy { it }.eachCount()

/** Einträge eines Monats oder des ganzen Jahres, älteste zuerst. */
fun entriesOf(
    entries: List<DiaryEntry>,
    month: YearMonth,
    wholeYear: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
): List<DiaryEntry> = entries.filter {
    val date = localDate(it.entry.createdAt, zone)
    !it.isBlank && date.year == month.year && (wholeYear || date.month == month.month)
}.sortedBy { it.entry.createdAt }

private const val DAY = 24 * 60 * 60 * 1000L

/** Ob es Einträge gibt, die seit über 30 Tagen (ganz ohne Sicherung: seit über 7 Tagen) nirgends gesichert sind. */
fun needsBackup(entries: List<DiaryEntry>, lastBackup: Long, hiddenUntil: Long, now: Long): Boolean {
    if (now < hiddenUntil) return false
    val unsaved = entries.filter { !it.isBlank && it.entry.updatedAt > lastBackup }
    return if (lastBackup == 0L) {
        unsaved.any { now - it.entry.createdAt > 7 * DAY }
    } else {
        unsaved.isNotEmpty() && now - lastBackup > 30 * DAY
    }
}

/** Der nächste Zeitpunkt mit dieser Uhrzeit nach [now]. */
fun nextReminder(now: ZonedDateTime, minutes: Int): ZonedDateTime {
    fun on(date: LocalDate) = date.atTime(minutes / 60, minutes % 60).atZone(now.zone)
    val today = on(now.toLocalDate())
    return if (today.isAfter(now)) today else on(now.toLocalDate().plusDays(1))
}
