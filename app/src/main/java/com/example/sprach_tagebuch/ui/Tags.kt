package com.example.sprach_tagebuch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.text.addTag

/** Schlagwörter über der Liste; ein zweiter Tipp hebt den Filter wieder auf. */
@Composable
fun TagFilter(tags: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    if (tags.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tags, key = { it }) { tag ->
            FilterChip(
                selected = tag == selected,
                onClick = { onSelect(if (tag == selected) null else tag) },
                label = { Text(tag) },
            )
        }
    }
}

/** Schlagwörter des offenen Eintrags mit Knopf zum Hinzufügen, dahinter [more] in derselben Reihe. */
@Composable
fun TagEditor(tags: List<String>, known: List<String>, onChange: (List<String>) -> Unit, more: @Composable () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag ->
            InputChip(
                selected = false,
                onClick = { onChange(tags - tag) },
                label = { Text(tag) },
                trailingIcon = {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        stringResource(R.string.tag_remove, tag),
                        Modifier.size(18.dp),
                    )
                },
            )
        }
        AssistChip(
            onClick = { adding = true },
            label = { Text(stringResource(R.string.tag)) },
            leadingIcon = {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add), Modifier.size(18.dp))
            },
        )
        more()
    }
    if (adding) {
        TagDialog(known.filter { it !in tags }, onDismiss = { adding = false }) {
            adding = false
            onChange(addTag(tags, it, known))
        }
    }
}

@Composable
private fun TagDialog(suggestions: List<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var word by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tag_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it },
                    label = { Text(stringResource(R.string.tag)) },
                    supportingText = { Text(stringResource(R.string.tag_example)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (word.isNotBlank()) onAdd(word) }),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.filter { it.contains(word.trim(), ignoreCase = true) }.take(8).forEach { tag ->
                        SuggestionChip(onClick = { onAdd(tag) }, label = { Text(tag) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = word.isNotBlank(), onClick = { onAdd(word) }) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
