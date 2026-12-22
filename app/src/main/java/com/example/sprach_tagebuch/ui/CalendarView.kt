package com.example.sprach_tagebuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.Attachment
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.text.firstDayOfWeek
import com.example.sprach_tagebuch.text.localDate
import com.example.sprach_tagebuch.text.monthDays
import com.example.sprach_tagebuch.text.moodCounts
import com.example.sprach_tagebuch.ui.theme.LocalDark
import com.example.sprach_tagebuch.ui.theme.moodTint
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** Monatsblatt; darunter stehen die Einträge des gewählten Tages und der Stimmungsverlauf. */
@Composable
fun CalendarView(entries: List<DiaryEntry>, file: (Attachment) -> File, onOpen: (Long) -> Unit) {
    val today = LocalDate.now()
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selectedDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val month = YearMonth.parse(monthText)
    val selected = LocalDate.ofEpochDay(selectedDay)
    val byDay = remember(entries) { entries.filter { !it.isBlank }.groupBy { localDate(it.entry.createdAt) } }
    val moods = remember(entries, month) { moodCounts(entries, month) }
    val ofDay = byDay[selected].orEmpty()

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "month") {
            Month(month, today, selected, byDay, onMonth = { monthText = it.toString() }) {
                selectedDay = it.toEpochDay()
            }
        }
        if (ofDay.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.calendar_empty),
                    Modifier.fillMaxWidth().padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        items(ofDay, key = { it.entry.id }) { item ->
            EntryCard(item, item.images.firstOrNull()?.let(file)) { onOpen(item.entry.id) }
        }
        if (moods.isNotEmpty()) item(key = "moods") { MoodHistory(moods) }
    }
}

@Composable
private fun Month(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    entries: Map<LocalDate, List<DiaryEntry>>,
    onMonth: (YearMonth) -> Unit,
    onDay: (LocalDate) -> Unit,
) {
    val locale = currentLocale()
    val firstDay = firstDayOfWeek(locale)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_previous, R.string.previous_month) { onMonth(month.minusMonths(1)) }
            Text(
                month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.uppercaseChar() },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            ActionIcon(R.drawable.ic_next, R.string.next_month) { onMonth(month.plusMonths(1)) }
        }
        Row(Modifier.padding(vertical = 4.dp)) {
            repeat(7) {
                Text(
                    firstDay.plus(it.toLong()).getDisplayName(TextStyle.SHORT_STANDALONE, locale),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        monthDays(month, firstDay).chunked(7).forEach { week ->
            Row {
                week.forEach { day ->
                    Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
                        if (day != null) Day(day, day == today, day == selected, entries[day].orEmpty()) { onDay(day) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Day(day: LocalDate, today: Boolean, selected: Boolean, entries: List<DiaryEntry>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val mood = entries.firstNotNullOfOrNull { it.entry.mood }
    val background = when {
        selected -> colors.primary
        mood != null -> moodTint(mood, LocalDark.current)
        entries.isNotEmpty() -> colors.primaryContainer
        else -> Color.Transparent
    }
    val label = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(currentLocale()))
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.5.dp, if (today) colors.primary else Color.Transparent, CircleShape)
            .selectable(selected, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.dayOfMonth.toString(),
            color = if (selected) colors.onPrimary else colors.onSurface,
            fontWeight = if (entries.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
        )
        if (entries.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(5.dp)
                    .background(if (selected) colors.onPrimary else colors.primary, CircleShape),
            )
        }
    }
}
