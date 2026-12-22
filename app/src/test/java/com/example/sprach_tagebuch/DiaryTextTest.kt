package com.example.sprach_tagebuch

import com.example.sprach_tagebuch.data.Attachment
import com.example.sprach_tagebuch.data.AttachmentKind
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.Entry
import com.example.sprach_tagebuch.data.Mood
import com.example.sprach_tagebuch.text.addTag
import com.example.sprach_tagebuch.text.allTags
import com.example.sprach_tagebuch.text.entriesOf
import com.example.sprach_tagebuch.text.lookBack
import com.example.sprach_tagebuch.text.moodCounts
import com.example.sprach_tagebuch.text.needsBackup
import com.example.sprach_tagebuch.text.nextReminder
import com.example.sprach_tagebuch.text.Insertion
import com.example.sprach_tagebuch.text.Period
import com.example.sprach_tagebuch.text.entriesIn
import com.example.sprach_tagebuch.text.exportText
import com.example.sprach_tagebuch.text.filterEntries
import com.example.sprach_tagebuch.text.findLinks
import com.example.sprach_tagebuch.text.firstDayOfWeek
import com.example.sprach_tagebuch.text.insertWords
import com.example.sprach_tagebuch.text.monthDays
import com.example.sprach_tagebuch.text.withScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

class DiaryTextTest {
    private fun entry(id: Long, text: String, at: String = "2026-12-22T08:00:00Z") =
        DiaryEntry(Entry(id, text, Instant.parse(at).toEpochMilli()), emptyList())

    @Test
    fun `Diktat bekommt Leerzeichen und grossen Satzanfang`() {
        assertEquals(Insertion("Heute war", 9), insertWords("", 0, 0, "heute war", true))
        assertEquals(Insertion("Heute war schön", 15), insertWords("Heute war", 9, 9, "schön", true))
        assertEquals("Gut. Dann weiter", insertWords("Gut.", 4, 4, "dann weiter", true).text)
    }

    @Test
    fun `Diktat in der Mitte und ueber einer Markierung`() {
        assertEquals("Ich war sehr müde.", insertWords("Ich war müde.", 7, 7, "sehr", true).text)
        assertEquals("Ich war wach.", insertWords("Ich war müde.", 8, 12, "wach", true).text)
    }

    @Test
    fun `Links bleiben kleingeschrieben und werden ohne Satzzeichen erkannt`() {
        assertEquals("https://a.de", insertWords("", 0, 0, withScheme(" a.de "), false).text)
        assertEquals(
            listOf("https://a.de/x?y=1", "www.b.ru"),
            findLinks("Siehe https://a.de/x?y=1. Und (www.b.ru), nochmal https://a.de/x?y=1"),
        )
    }

    @Test
    fun `Suche findet auch russische Grossbuchstaben`() {
        val all = listOf(entry(1, "Сегодня был в Москве"), entry(2, "Schule"), entry(3, " "))
        assertEquals(listOf(1L), filterEntries(all, "москве СЕГОДНЯ").map { it.entry.id })
        assertEquals(listOf(1L, 2L), filterEntries(all, "").map { it.entry.id })
    }

    @Test
    fun `Export nach Zeitraum, aelteste zuerst`() {
        val all = listOf(entry(2, "neu"), entry(1, "alt", "2026-12-18T08:00:00Z"), entry(3, "uralt", "2026-01-01T08:00:00Z"))
        val now = Instant.parse("2026-12-22T09:00:00Z")
        assertEquals(listOf(1L, 2L), entriesIn(all, Period.WEEK, now).map { it.entry.id })
        assertEquals(listOf(3L, 1L, 2L), entriesIn(all, Period.ALL, now).map { it.entry.id })
    }

    @Test
    fun `Exporttext enthaelt Datum, Text und Anhaenge`() {
        val item = entry(1, "Hallo").copy(attachments = listOf(Attachment(1, 1, AttachmentKind.IMAGE, "x.jpg")))
        val text = exportText(listOf(item), Locale.GERMANY, ZoneOffset.UTC) { "${it.images.size} Bild" }
        assertTrue(text, text.startsWith("Dienstag, 22. Dezember 2026, 08:00"))
        assertTrue(text, text.endsWith("Hallo\n\n[1 Bild]\n"))
    }

    @Test
    fun `Monatsblatt beginnt am richtigen Wochentag`() {
        // Der 1. Dezember 2026 ist ein Dienstag.
        val german = monthDays(java.time.YearMonth.of(2026, 12), java.time.DayOfWeek.MONDAY)
        assertEquals(35, german.size)
        assertEquals(1, german.indexOfFirst { it != null })
        assertEquals(31, german.count { it != null })
        assertEquals(2, monthDays(java.time.YearMonth.of(2026, 12), java.time.DayOfWeek.SUNDAY).indexOfFirst { it != null })
        assertEquals(28, monthDays(java.time.YearMonth.of(2027, 2), java.time.DayOfWeek.MONDAY).size)
    }

    @Test
    fun `Woche beginnt auf Deutsch und Russisch am Montag`() {
        val monday = java.time.DayOfWeek.MONDAY
        assertEquals(monday, firstDayOfWeek(Locale("de"), Locale.US))
        assertEquals(monday, firstDayOfWeek(Locale("ru"), Locale.US))
        assertEquals(monday, firstDayOfWeek(Locale.GERMANY))
        assertEquals(monday, firstDayOfWeek(Locale("en"), Locale.GERMANY))
        assertEquals(java.time.DayOfWeek.SUNDAY, firstDayOfWeek(Locale.US))
    }

    @Test
    fun `Schlagwoerter werden sauber und ohne Doppelte uebernommen`() {
        assertEquals(listOf("Familie"), addTag(emptyList(), "  #Familie "))
        assertEquals(listOf("Familie"), addTag(listOf("Familie"), "familie"))
        assertEquals(listOf("Urlaub"), addTag(emptyList(), "urlaub", known = listOf("Urlaub")))
        assertEquals(listOf("a b"), addTag(emptyList(), "a \n b"))
        assertEquals(emptyList<String>(), addTag(emptyList(), " # "))
        val all = listOf(tagged(1, "B", "a"), tagged(2, "B"))
        assertEquals(listOf("B", "a"), allTags(all))
        assertEquals(listOf(1L), filterEntries(all, "", "a").map { it.entry.id })
        assertEquals(listOf(1L), filterEntries(all, "A").map { it.entry.id })
    }

    private fun tagged(id: Long, vararg tags: String) = entry(id, "x").let { it.copy(entry = it.entry.copy(tags = tags.toList())) }

    @Test
    fun `Rueckblick auf Vorjahre und Vormonat`() {
        val today = java.time.LocalDate.of(2026, 12, 22)
        val all = listOf(
            entry(1, "heute"),
            entry(2, "Vorjahr", "2025-12-22T08:00:00Z"),
            entry(3, "daneben", "2025-12-21T08:00:00Z"),
            entry(4, "Vormonat", "2026-11-22T08:00:00Z"),
            entry(5, "vor drei Jahren", "2023-12-22T08:00:00Z"),
        )
        assertEquals(listOf(1 to 2L, 0 to 4L, 3 to 5L), lookBack(all, today, ZoneOffset.UTC).map { it.years to it.entry.entry.id })
    }

    @Test
    fun `Sicherungshinweis nur bei ungesicherten Eintraegen`() {
        val now = Instant.parse("2026-12-22T09:00:00Z").toEpochMilli()
        val day = 24 * 60 * 60 * 1000L
        val new = listOf(entry(1, "neu"))
        val old = listOf(entry(1, "alt", "2026-12-01T08:00:00Z"))
        assertEquals(false, needsBackup(new, 0, 0, now))
        assertEquals(true, needsBackup(old, 0, 0, now))
        assertEquals(false, needsBackup(old, 0, now + 1, now))
        assertEquals(false, needsBackup(new, now - 29 * day, 0, now))
        assertEquals(true, needsBackup(new, now - 31 * day, 0, now))
        // Seit der letzten Sicherung nichts Neues geschrieben.
        assertEquals(false, needsBackup(listOf(entry(1, "x", "2026-01-01T08:00:00Z")), now - 31 * day, 0, now))
    }

    @Test
    fun `Naechste Erinnerung heute oder morgen, auch bei Zeitumstellung`() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        fun at(text: String) = java.time.LocalDateTime.parse(text).atZone(zone)
        assertEquals(at("2026-12-22T20:00"), nextReminder(at("2026-12-22T19:59"), 20 * 60))
        assertEquals(at("2026-12-23T20:00"), nextReminder(at("2026-12-22T20:00"), 20 * 60))
        assertEquals(at("2027-03-28T20:00"), nextReminder(at("2027-03-27T21:00"), 20 * 60))
    }

    @Test
    fun `Monat, Jahr und Stimmungen werden richtig gezaehlt`() {
        val month = java.time.YearMonth.of(2026, 12)
        val all = listOf(entry(1, "a"), entry(2, "b", "2026-03-01T08:00:00Z"), entry(3, "c", "2025-12-22T08:00:00Z"))
            .map { it.copy(entry = it.entry.copy(mood = Mood.CALM)) }
        assertEquals(listOf(1L), entriesOf(all, month, false, ZoneOffset.UTC).map { it.entry.id })
        assertEquals(listOf(2L, 1L), entriesOf(all, month, true, ZoneOffset.UTC).map { it.entry.id })
        assertEquals(mapOf(Mood.CALM to 1), moodCounts(all, month, ZoneOffset.UTC))
    }
}
