package com.example.sprach_tagebuch

import com.example.sprach_tagebuch.data.Attachment
import com.example.sprach_tagebuch.data.AttachmentKind
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.Entry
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
}
