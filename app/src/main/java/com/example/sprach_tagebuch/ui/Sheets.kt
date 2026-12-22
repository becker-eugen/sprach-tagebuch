package com.example.sprach_tagebuch.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.Appearance
import com.example.sprach_tagebuch.data.ColorTheme
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.Language
import com.example.sprach_tagebuch.data.Settings
import com.example.sprach_tagebuch.text.Period
import com.example.sprach_tagebuch.text.entriesIn
import com.example.sprach_tagebuch.text.exportText
import com.example.sprach_tagebuch.text.videosToSend
import com.example.sprach_tagebuch.ui.theme.LocalDark
import com.example.sprach_tagebuch.ui.theme.colorsFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(@StringRes title: Int, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
internal fun Heading(@StringRes text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(top = 20.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun ColorChoice(model: DiaryViewModel) {
    val dark = LocalDark.current
    Row(Modifier.fillMaxWidth()) {
        listOf(
            ColorTheme.FOREST to R.string.color_forest,
            ColorTheme.SEA to R.string.color_sea,
            ColorTheme.BERRY to R.string.color_berry,
            ColorTheme.SAND to R.string.color_sand,
        ).forEach { (theme, label) ->
            val selected = model.colorTheme == theme
            val ring = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected, role = Role.RadioButton) { model.chooseColorTheme(theme) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .border(2.dp, ring, CircleShape)
                        .padding(5.dp)
                        .background(colorsFor(theme, dark).primary, CircleShape),
                )
                Text(
                    stringResource(label),
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun SettingsSheet(
    model: DiaryViewModel,
    settings: Settings,
    backupActions: BackupActions,
    onTurnOnLock: () -> Unit,
    onLanguageChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    var appLanguage by remember { mutableStateOf(settings.appLanguage) }
    Sheet(R.string.settings, onDismiss) {
        BackupSection(model, backupActions, onDismiss)
        LockSection(model) { onDismiss(); onTurnOnLock() }
        ReminderSection(model, onDismiss)
        Heading(R.string.appearance)
        listOf(
            Appearance.SYSTEM to R.string.like_phone,
            Appearance.LIGHT to R.string.appearance_light,
            Appearance.DARK to R.string.appearance_dark,
        ).forEach { (value, label) ->
            Choice(stringResource(label), model.appearance == value) { model.chooseAppearance(value) }
        }
        Heading(R.string.color_theme)
        ColorChoice(model)
        Heading(R.string.app_language)
        (listOf(null) + Language.entries).forEach { language ->
            Choice(language?.label ?: stringResource(R.string.like_phone), appLanguage == language) {
                if (appLanguage != language) {
                    appLanguage = language
                    settings.appLanguage = language
                    onLanguageChanged()
                }
            }
        }
        SpeechLanguageSection(model)
        Text(
            stringResource(R.string.privacy_note),
            Modifier.padding(top = 20.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Gemini nimmt zehn Dateien auf einmal, eine davon ist die PDF-Datei. */
private const val MAX_AI_VIDEOS = 9

@Composable
fun ExportSheet(model: DiaryViewModel, entries: List<DiaryEntry>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = currentLocale()
    val prompt = stringResource(R.string.ai_prompt)
    val aiTitle = stringResource(R.string.export_ai)
    val pdfTitle = stringResource(R.string.app_name)
    val settings = remember { Settings(context) }
    var withPictures by remember { mutableStateOf(settings.aiPictures) }
    var withVideos by remember { mutableStateOf(settings.aiVideos) }
    var preparing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var period by rememberSaveable { mutableStateOf(Period.WEEK) }
    val chosen = remember(entries, period) { entriesIn(entries, period) }
    fun text() = exportText(chosen, locale) { context.exportNote(it) }

    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                val content = text()
                val saved = withContext(Dispatchers.IO) {
                    try {
                        val stream = context.contentResolver.openOutputStream(uri, "wt")
                        stream?.use { it.write(content.toByteArray()) }
                        stream != null
                    } catch (_: IOException) {
                        false
                    }
                }
                model.message = if (saved) R.string.export_saved else R.string.export_failed
                onDismiss()
            }
        }
    }

    Sheet(R.string.export, onDismiss) {
        Heading(R.string.export_period)
        listOf(
            Period.WEEK to R.string.period_week,
            Period.MONTH to R.string.period_month,
            Period.ALL to R.string.period_all,
        ).forEach { (value, label) ->
            Choice(stringResource(label), period == value) { period = value }
        }
        if (chosen.isEmpty()) {
            Text(stringResource(R.string.export_empty), Modifier.padding(vertical = 8.dp))
        }
        val hasPictures = chosen.any { it.cover != null }
        val hasVideos = chosen.any { it.videos.isNotEmpty() }
        if (hasPictures) {
            SwitchRow(stringResource(R.string.ai_pictures), withPictures) {
                withPictures = it
                settings.aiPictures = it
            }
            if (withPictures) {
                SmallHint(if (hasVideos && withVideos) R.string.ai_pictures_only_hint else R.string.ai_pictures_hint)
            }
            if (withPictures && hasVideos) {
                SwitchRow(stringResource(R.string.ai_videos), withVideos) {
                    withVideos = it
                    settings.aiVideos = it
                }
                if (withVideos) SmallHint(R.string.ai_videos_hint)
            }
        }
        Button(
            onClick = {
                scope.launch {
                    val sent = if (hasPictures && withPictures) {
                        preparing = true
                        val videos = if (withVideos) videosToSend(chosen, MAX_AI_VIDEOS) else emptyList()
                        val file = model.pdfForAi(pdfTitle, prompt, chosen, videos.toMap())
                        file?.let {
                            context.sharePdf(it, videos.map { (video, name) -> model.file(video) to name }, prompt, aiTitle)
                        }
                    } else {
                        context.shareText(prompt + "\n\n" + text(), aiTitle)
                    }
                    when (sent) {
                        null -> model.message = R.string.ai_pdf_failed
                        false -> model.message = R.string.error_open
                        true -> Unit
                    }
                    onDismiss()
                }
            },
            enabled = chosen.isNotEmpty() && !preparing,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { Text(stringResource(if (preparing) R.string.pdf_working else R.string.export_ai)) }
        OutlinedButton(
            onClick = { saveFile.launch("Tagebuch-${LocalDate.now()}.txt") },
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) { Text(stringResource(R.string.export_file)) }
        Text(
            stringResource(R.string.export_ai_hint),
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PdfSection(model, entries, onDismiss)
    }
}
