package com.example.sprach_tagebuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.Mood
import com.example.sprach_tagebuch.text.LookBack

@Composable
internal fun BackupDue(onBackup: () -> Unit, onLater: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
            Text(stringResource(R.string.backup_due_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.backup_due_text),
                Modifier.padding(top = 2.dp, end = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onLater) {
                    Text(stringResource(R.string.later), color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                TextButton(onClick = onBackup) {
                    Text(stringResource(R.string.backup_now), color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
    }
}

@Composable
internal fun LookBackCard(item: LookBack, onClick: () -> Unit) {
    val title = if (item.years == 0) {
        stringResource(R.string.month_ago)
    } else {
        pluralStringResource(R.plurals.years_ago, item.years, item.years)
    }
    val entry = item.entry.entry
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                entry.text.trim().ifEmpty { stringResource(entry.mood?.label ?: R.string.no_text) },
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Wie oft welche Stimmung im gezeigten Monat vorkam. */
@Composable
internal fun MoodHistory(counts: Map<Mood, Int>) {
    val most = counts.values.maxOrNull() ?: return
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.mood_history), style = MaterialTheme.typography.titleMedium)
            Mood.entries.forEach { mood ->
                val count = counts[mood] ?: 0
                Row(
                    Modifier.semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(mood.symbol, Modifier.width(28.dp).clearAndSetSemantics {})
                    Text(
                        stringResource(mood.label),
                        Modifier.width(112.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Box(Modifier.weight(1f)) {
                        if (count > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth(count / most.toFloat())
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                    Text(
                        count.toString(),
                        Modifier.width(32.dp),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}
