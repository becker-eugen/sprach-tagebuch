package com.example.sprach_tagebuch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.SpeechLanguage

private enum class LanguageDialog { ADD, REMOVE }

/** Knopf mit der Diktiersprache; das Menü wechselt sie und ändert die Auswahl. */
@Composable
fun LanguageMenu(model: DiaryViewModel) {
    var open by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<LanguageDialog?>(null) }
    fun show(next: LanguageDialog) {
        open = false
        dialog = next
    }

    TextButton(onClick = { open = true }) { Text(model.speechLanguage.code) }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        model.speechLanguages.forEach { language ->
            val selected = language == model.speechLanguage
            DropdownMenuItem(
                text = {
                    Text(
                        language.name(among = model.speechLanguages),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                },
                onClick = {
                    open = false
                    model.chooseSpeechLanguage(language)
                },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.language_add)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_add), null) },
            onClick = { show(LanguageDialog.ADD) },
        )
        // Eine Sprache muss immer übrig bleiben.
        if (model.speechLanguages.size > 1) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.language_remove)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                onClick = { show(LanguageDialog.REMOVE) },
            )
        }
    }
    LanguageDialogs(model, dialog) { dialog = null }
}

/** Dieselbe Auswahl in den Einstellungen. */
@Composable
internal fun SpeechLanguageSection(model: DiaryViewModel) {
    var dialog by rememberSaveable { mutableStateOf<LanguageDialog?>(null) }
    Heading(R.string.speech_language)
    model.speechLanguages.forEach { language ->
        Choice(language.name(among = model.speechLanguages), model.speechLanguage == language) { model.chooseSpeechLanguage(language) }
    }
    TextButton(onClick = { dialog = LanguageDialog.ADD }) { Text(stringResource(R.string.language_add)) }
    if (model.speechLanguages.size > 1) {
        TextButton(onClick = { dialog = LanguageDialog.REMOVE }) { Text(stringResource(R.string.language_remove)) }
    }
    LanguageDialogs(model, dialog) { dialog = null }
}

@Composable
private fun LanguageDialogs(model: DiaryViewModel, dialog: LanguageDialog?, onDismiss: () -> Unit) {
    when (dialog) {
        LanguageDialog.ADD -> AddLanguage(model.speechLanguages, onDismiss) {
            onDismiss()
            model.addSpeechLanguage(it)
        }
        LanguageDialog.REMOVE -> RemoveLanguage(model.speechLanguages, onDismiss, model::removeSpeechLanguage)
        null -> Unit
    }
}

@Composable
private fun AddLanguage(present: List<SpeechLanguage>, onDismiss: () -> Unit, onAdd: (SpeechLanguage) -> Unit) {
    val locale = currentLocale()
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(present, query, locale) { SpeechLanguage.toAdd(present, query, locale) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_add)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.language_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (found.isEmpty()) {
                    Text(stringResource(R.string.no_hits), Modifier.padding(vertical = 16.dp))
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(found, key = { it.tag }) { language ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onAdd(language) }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(language.name(locale), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                language.name(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun RemoveLanguage(present: List<SpeechLanguage>, onDismiss: () -> Unit, onRemove: (SpeechLanguage) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_remove)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(present, key = { it.tag }) { language ->
                    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(language.name(among = present), Modifier.weight(1f))
                        if (present.size > 1) {
                            TextButton(onClick = { onRemove(language) }) { Text(stringResource(R.string.remove)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}
