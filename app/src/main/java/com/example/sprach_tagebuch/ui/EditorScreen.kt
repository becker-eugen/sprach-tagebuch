package com.example.sprach_tagebuch.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.Editor
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.audio.Dictation
import com.example.sprach_tagebuch.data.Attachment
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.Language
import com.example.sprach_tagebuch.data.Mood
import com.example.sprach_tagebuch.text.allTags
import com.example.sprach_tagebuch.text.exportText
import com.example.sprach_tagebuch.text.findLinks
import com.example.sprach_tagebuch.text.formatDate
import com.example.sprach_tagebuch.text.formatDuration
import com.example.sprach_tagebuch.text.formatTime
import com.example.sprach_tagebuch.text.withScheme
import com.example.sprach_tagebuch.ui.theme.LocalDark
import com.example.sprach_tagebuch.ui.theme.moodTint
import kotlinx.coroutines.delay

@Composable
fun EditorScreen(model: DiaryViewModel, editor: Editor, entries: List<DiaryEntry>) {
    val entry = entries.firstOrNull { it.entry.id == editor.id }
    val context = LocalContext.current
    val locale = currentLocale()
    val shareTitle = stringResource(R.string.share_entry)
    val focus = remember { FocusRequester() }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var askLink by rememberSaveable { mutableStateOf(false) }
    var openImage by remember { mutableStateOf<Attachment?>(null) }
    var memoToDelete by remember { mutableStateOf<Attachment?>(null) }
    val withMicrophone = rememberMicrophone(onDenied = { model.message = R.string.error_permission })
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) {
        model.addImages(it)
    }

    BackHandler { model.close() }
    // Beim Schreiben eines neuen Eintrags geht die Tastatur gleich auf.
    LaunchedEffect(editor.id) {
        if (editor.startTyping) focus.requestFocus()
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_back, R.string.back) { model.close() }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    formatDate(editor.createdAt, locale),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    formatTime(editor.createdAt, locale),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ActionIcon(R.drawable.ic_share, R.string.share_entry) {
                val current = entry?.copy(
                    entry = entry.entry.copy(text = editor.text.text, mood = editor.mood, tags = editor.tags),
                )
                if (current != null && !current.isBlank) {
                    val text = exportText(listOf(current), locale) { context.exportNote(it) }
                    if (!context.shareText(text, shareTitle)) {
                        model.message = R.string.error_open
                    }
                }
            }
            ActionIcon(R.drawable.ic_delete, R.string.delete) { confirmDelete = true }
        }

        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            MoodPicker(editor.mood, model::chooseMood)
            TagEditor(editor.tags, remember(entries) { allTags(entries) }, model::changeTags)
            BasicTextField(
                value = editor.text,
                onValueChange = model::changeText,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 160.dp)
                    .focusRequester(focus),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                decorationBox = { field ->
                    if (editor.text.text.isEmpty()) {
                        Text(
                            stringResource(R.string.entry_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    field()
                },
            )
            Images(model, entry?.images.orEmpty()) { openImage = it }
            entry?.memos.orEmpty().forEach { memo ->
                MemoRow(
                    memo,
                    playing = model.player.playingId == memo.id,
                    onPlay = { model.togglePlayback(memo) },
                    onDelete = { memoToDelete = memo },
                )
            }
            Links(remember(editor.text.text) { findLinks(editor.text.text) }) { model.message = R.string.error_open }
            Spacer(Modifier.size(24.dp))
        }

        AudioStatus(model)
        Tools(
            model = model,
            onDictate = { withMicrophone(model::toggleDictation) },
            onMemo = { withMicrophone(model::toggleRecording) },
            onImage = {
                pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onLink = { askLink = true },
        )
    }

    if (confirmDelete) {
        ConfirmDelete(
            R.string.delete_entry_title,
            R.string.delete_entry_text,
            onDismiss = { confirmDelete = false },
            onDelete = model::deleteOpenEntry,
        )
    }
    memoToDelete?.let { memo ->
        ConfirmDelete(
            R.string.delete_memo_title,
            onDismiss = { memoToDelete = null },
            onDelete = { model.deleteAttachment(memo) },
        )
    }
    if (askLink) {
        LinkDialog(onDismiss = { askLink = false }) {
            askLink = false
            model.insertLink(it)
        }
    }
    openImage?.let { image -> ImageDialog(model, image) { openImage = null } }
}

@Composable
private fun Images(model: DiaryViewModel, images: List<Attachment>, onOpen: (Attachment) -> Unit) {
    if (images.isEmpty()) return
    LazyRow(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        items(images, key = { it.id }) { image ->
            StoredImage(
                model.file(image),
                600,
                Modifier.size(140.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpen(image) },
            )
        }
    }
}

@Composable
private fun MemoRow(memo: Attachment, playing: Boolean, onPlay: () -> Unit, onDelete: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (playing) {
                ActionIcon(R.drawable.ic_stop, R.string.stop, onClick = onPlay)
            } else {
                ActionIcon(R.drawable.ic_play, R.string.play, onClick = onPlay)
            }
            Text(
                "${stringResource(R.string.memo)} · ${formatDuration(memo.durationMs)}",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            ActionIcon(R.drawable.ic_close, R.string.delete, onClick = onDelete)
        }
    }
}

@Composable
private fun Links(links: List<String>, onError: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    links.forEach { link ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) {
                    try {
                        uriHandler.openUri(withScheme(link))
                    } catch (_: IllegalArgumentException) {
                        onError()
                    }
                }
                .heightIn(min = 48.dp)
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_link), null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(
                link,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Stimmung wählen; ein zweiter Tipp auf dasselbe Symbol nimmt sie wieder weg. */
@Composable
private fun MoodPicker(selected: Mood?, onChoose: (Mood?) -> Unit) {
    val dark = LocalDark.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mood.entries.forEach { mood ->
            val label = stringResource(mood.label)
            val active = mood == selected
            val background by animateColorAsState(
                if (active) moodTint(mood, dark) else MaterialTheme.colorScheme.background,
            )
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(background)
                    .selectable(active, role = Role.RadioButton) { onChoose(if (active) null else mood) }
                    .clearAndSetSemantics {
                        contentDescription = label
                        this.selected = active
                        role = Role.RadioButton
                        onClick { onChoose(if (active) null else mood); true }
                    },
                contentAlignment = Alignment.Center,
            ) { Text(mood.symbol, fontSize = 24.sp, modifier = Modifier.alpha(if (active || selected == null) 1f else 0.45f)) }
        }
        if (selected != null) {
            Text(
                stringResource(selected.label),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Zeigt beim Diktieren den vorläufigen Text und beim Aufnehmen die Zeit. */
@Composable
private fun AudioStatus(model: DiaryViewModel) {
    val recording = model.recorder.current
    val text = when {
        recording != null -> {
            var now by remember(recording) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
            LaunchedEffect(recording) {
                while (true) {
                    now = SystemClock.elapsedRealtime()
                    delay(500)
                }
            }
            stringResource(R.string.recording, formatDuration((now - recording.startedAt).coerceAtLeast(0)))
        }
        model.dictation.state == Dictation.State.FINISHING -> stringResource(R.string.finishing)
        model.dictation.state == Dictation.State.LISTENING ->
            model.dictation.partial.ifBlank { stringResource(R.string.listening) }
        else -> return
    }
    Surface(
        Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            AudioWave(
                level = { if (model.recorder.current != null) model.recorder.level() else model.dictation.level },
                Modifier.fillMaxWidth().height(40.dp),
            )
            Text(text, Modifier.padding(top = 8.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Tools(
    model: DiaryViewModel,
    onDictate: () -> Unit,
    onMemo: () -> Unit,
    onImage: () -> Unit,
    onLink: () -> Unit,
) {
    val dictating = model.dictation.state != Dictation.State.OFF
    val recording = model.recorder.current != null
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tool(
                if (dictating) R.drawable.ic_stop else R.drawable.ic_mic,
                stringResource(if (dictating) R.string.stop else R.string.dictate),
                active = dictating,
                prominent = true,
                onClick = onDictate,
            )
            LanguageTool(model)
            Tool(
                if (recording) R.drawable.ic_stop else R.drawable.ic_memo,
                stringResource(if (recording) R.string.stop else R.string.memo),
                active = recording,
                onClick = onMemo,
            )
            Tool(R.drawable.ic_image, stringResource(R.string.picture), onClick = onImage)
            Tool(R.drawable.ic_link, stringResource(R.string.link), onClick = onLink)
        }
    }
}

@Composable
private fun RowScope.Tool(
    icon: Int,
    label: String,
    active: Boolean = false,
    prominent: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        active -> colors.tertiary
        prominent -> colors.primary
        else -> Color.Transparent
    }
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = background, contentColor = when {
            active -> colors.onTertiary
            prominent -> colors.onPrimary
            else -> colors.onSurfaceVariant
        }) {
            Icon(painterResource(icon), null, Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Schneller Wechsel der Diktiersprache. */
@Composable
private fun RowScope.LanguageTool(model: DiaryViewModel) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.weight(0.7f), contentAlignment = Alignment.Center) {
        TextButton(onClick = { open = true }) { Text(model.speechLanguage.code.uppercase()) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Language.entries.forEach { language ->
                DropdownMenuItem(
                    text = { Text(language.label) },
                    onClick = {
                        open = false
                        model.chooseSpeechLanguage(language)
                    },
                )
            }
        }
    }
}

@Composable
private fun LinkDialog(onDismiss: () -> Unit, onInsert: (String) -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.link_title)) },
        text = {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                placeholder = { Text("https://") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
        },
        confirmButton = {
            TextButton(enabled = link.isNotBlank(), onClick = { onInsert(link) }) {
                Text(stringResource(R.string.insert))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ImageDialog(model: DiaryViewModel, image: Attachment, onDismiss: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Column {
                Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    ActionIcon(R.drawable.ic_close, R.string.back, onClick = onDismiss)
                    ActionIcon(R.drawable.ic_delete, R.string.delete) { confirm = true }
                }
                StoredImage(model.file(image), 2048, Modifier.weight(1f).fillMaxWidth(), ContentScale.Fit)
            }
        }
        if (confirm) {
            ConfirmDelete(R.string.delete_image_title, onDismiss = { confirm = false }) {
                onDismiss()
                model.deleteAttachment(image)
            }
        }
    }
}
