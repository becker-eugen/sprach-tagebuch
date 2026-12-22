package com.example.sprach_tagebuch.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.text.entriesOf
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
internal fun PdfSection(model: DiaryViewModel, entries: List<DiaryEntry>, onDismiss: () -> Unit) {
    val locale = currentLocale()
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var wholeYear by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.parse(monthText)
    val chosen = remember(entries, month, wholeYear) { entriesOf(entries, month, wholeYear) }
    val period = if (wholeYear) {
        month.year.toString()
    } else {
        month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.uppercaseChar() }
    }
    val title = stringResource(R.string.pdf_title, period)
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            model.savePdf(uri, title, chosen, monthHeadings = wholeYear)
            onDismiss()
        }
    }
    fun move(steps: Long) {
        val moved = if (wholeYear) month.plusYears(steps) else month.plusMonths(steps)
        monthText = minOf(moved, YearMonth.now()).toString()
    }

    Heading(R.string.pdf)
    Choice(stringResource(R.string.pdf_month), !wholeYear) { wholeYear = false }
    Choice(stringResource(R.string.pdf_year), wholeYear) { wholeYear = true }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(R.drawable.ic_previous, R.string.pdf_previous) { move(-1) }
        Text(
            period,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        ActionIcon(R.drawable.ic_next, R.string.pdf_next) { move(1) }
    }
    if (chosen.isEmpty()) Text(stringResource(R.string.export_empty), Modifier.padding(vertical = 8.dp))
    OutlinedButton(
        onClick = { saveFile.launch("Tagebuch-${if (wholeYear) month.year else month}.pdf") },
        enabled = chosen.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.pdf_save)) }
    Text(
        stringResource(R.string.pdf_hint),
        Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
