package com.example.sprach_tagebuch.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.Settings
import com.example.sprach_tagebuch.text.allTags
import com.example.sprach_tagebuch.text.filterEntries
import com.example.sprach_tagebuch.text.formatTime
import com.example.sprach_tagebuch.text.localDate
import com.example.sprach_tagebuch.text.lookBack
import com.example.sprach_tagebuch.text.needsBackup
import com.example.sprach_tagebuch.ui.theme.LocalDark
import com.example.sprach_tagebuch.ui.theme.moodTint
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ListScreen(
    model: DiaryViewModel,
    entries: List<DiaryEntry>?,
    settings: Settings,
    onTurnOnLock: () -> Unit,
    onLanguageChanged: () -> Unit,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    val withMicrophone = rememberMicrophone(onDenied = { model.message = R.string.error_permission })
    val backupActions = rememberBackupActions(model)
    val locale = currentLocale()
    val tags = remember(entries) { allTags(entries.orEmpty()) }
    val tag = model.tagFilter?.takeIf { it in tags }
    val found = remember(entries, model.query, tag) { entries?.let { filterEntries(it, model.query, tag) } }
    val filtering = model.query.isNotBlank() || tag != null
    val today = LocalDate.now()
    val memories = remember(entries, today) { lookBack(entries.orEmpty(), today).take(3) }
    val backupDue = remember(entries, model.lastBackup, model.backupHintHiddenUntil) {
        needsBackup(entries.orEmpty(), model.lastBackup, model.backupHintHiddenUntil, System.currentTimeMillis())
    }
    val months = remember(found) { found.orEmpty().groupBy { YearMonth.from(localDate(it.entry.createdAt)) } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Greeting(Modifier.weight(1f))
                if (showCalendar) {
                    ActionIcon(R.drawable.ic_list, R.string.list) { showCalendar = false }
                } else {
                    ActionIcon(R.drawable.ic_calendar, R.string.calendar) { showCalendar = true }
                }
                ActionIcon(R.drawable.ic_share, R.string.export) { showExport = true }
                ActionIcon(R.drawable.ic_tune, R.string.settings) { showSettings = true }
            }
            if (!showCalendar) {
                SearchField(model.query) { model.query = it }
                TagFilter(tags, tag) { model.tagFilter = it }
            }

            when {
                showCalendar -> {
                    BackHandler { showCalendar = false }
                    CalendarView(entries.orEmpty(), model::file) { model.open(it) }
                }
                found == null -> Unit
                found.isEmpty() && !filtering ->
                    Hint(stringResource(R.string.empty_title), stringResource(R.string.empty_hint))
                found.isEmpty() -> Hint(stringResource(R.string.no_hits), null)
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!filtering && backupDue) {
                        item(key = "backup") { BackupDue(backupActions.create, model::postponeBackup) }
                    }
                    if (!filtering) {
                        items(memories, key = { "memory-${it.entry.entry.id}" }) { memory ->
                            LookBackCard(memory) { model.open(memory.entry.entry.id) }
                        }
                    }
                    months.forEach { (month, inMonth) ->
                        item(key = month.toString()) {
                            Text(
                                month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
                                    .replaceFirstChar { it.uppercaseChar() },
                                Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(inMonth, key = { it.entry.id }) { entry ->
                            EntryCard(entry, entry.images.firstOrNull()?.let(model::file)) {
                                model.open(entry.entry.id)
                            }
                        }
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallFloatingActionButton(
                onClick = { model.createEntry(startDictation = false) },
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) { Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.write)) }
            ExtendedFloatingActionButton(
                onClick = { withMicrophone { model.createEntry(startDictation = true) } },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(painterResource(R.drawable.ic_mic), stringResource(R.string.speak)) },
                text = { Text(stringResource(R.string.speak), style = MaterialTheme.typography.titleMedium) },
            )
        }
    }

    if (showSettings) {
        SettingsSheet(model, settings, backupActions, onTurnOnLock, onLanguageChanged) { showSettings = false }
    }
    if (showExport) ExportSheet(model, entries.orEmpty()) { showExport = false }
}

/** Begrüßung nach Tageszeit, bewusst ohne Namen, mit einer täglich wechselnden Frage. */
@Composable
private fun Greeting(modifier: Modifier) {
    val now = LocalDateTime.now()
    val questions = stringArrayResource(R.array.day_questions)
    Column(modifier) {
        Text(
            stringResource(greeting(now.hour)),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            now.format(DateTimeFormatter.ofPattern(datePattern(currentLocale()), currentLocale())),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            questions[now.dayOfYear % questions.size],
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun datePattern(locale: Locale): String = DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")

internal fun greeting(hour: Int) = when (hour) {
    in 5..10 -> R.string.good_morning
    in 11..17 -> R.string.good_day
    in 18..22 -> R.string.good_evening
    else -> R.string.good_night
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            { ActionIcon(R.drawable.ic_close, R.string.clear) { onChange("") } }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun Hint(title: String, text: String?) {
    Column(
        Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (text != null) {
            Spacer(Modifier.height(8.dp))
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun EntryCard(item: DiaryEntry, image: File?, onClick: () -> Unit) {
    val locale = currentLocale()
    val context = LocalContext.current
    val date = localDate(item.entry.createdAt)
    val mood = item.entry.mood
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = mood?.let { moodTint(it, LocalDark.current) }
                ?: MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
    ) {
        if (image != null) StoredImage(image, 1000, Modifier.fillMaxWidth().height(190.dp))
        Row(Modifier.padding(16.dp)) {
            Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    date.format(DateTimeFormatter.ofPattern("EE", locale)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.entry.text.trim().ifEmpty { stringResource(mood?.label ?: R.string.no_text) },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    listOfNotNull(formatTime(item.entry.createdAt, locale), context.attachmentNote(item))
                        .joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.entry.tags.isNotEmpty()) {
                    Text(
                        item.entry.tags.joinToString("  ") { "#$it" },
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (mood != null) {
                val label = stringResource(mood.label)
                Text(
                    mood.symbol,
                    Modifier.padding(start = 10.dp).clearAndSetSemantics { contentDescription = label },
                    fontSize = 24.sp,
                )
            }
        }
    }
}
