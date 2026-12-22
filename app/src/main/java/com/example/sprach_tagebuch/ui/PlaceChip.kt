package com.example.sprach_tagebuch.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.Place

/** Standort des offenen Eintrags: hinzufügen oder, wenn es ihn schon gibt, ansehen und ändern. */
@Composable
fun PlaceChip(model: DiaryViewModel, place: Place?, searching: Boolean) {
    val context = LocalContext.current
    val locale = currentLocale()
    var editing by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        // Der ungefähre Standort reicht für den Ort.
        if (granted.values.any { it }) model.findPlace(locale) else model.message = R.string.error_location_permission
    }
    AssistChip(
        onClick = {
            if (place != null) {
                editing = true
            } else {
                // Bei vorhandener Erlaubnis kommt die Antwort sofort, ohne dass ein Dialog erscheint.
                permission.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            }
        },
        enabled = !searching,
        label = {
            Text(
                place?.name ?: stringResource(if (searching) R.string.place_searching else R.string.place),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(painterResource(if (place == null) R.drawable.ic_add else R.drawable.ic_place), null, Modifier.size(18.dp))
        },
    )
    if (editing && place != null) {
        PlaceDialog(
            place,
            onDismiss = { editing = false },
            onChange = {
                editing = false
                model.changePlace(it)
            },
            onMap = { if (!context.showOnMap(place)) model.message = R.string.error_open },
        )
    }
}

@Composable
private fun PlaceDialog(place: Place, onDismiss: () -> Unit, onChange: (Place?) -> Unit, onMap: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(place.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.place)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.place_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                TextButton(onClick = onMap) { Text(stringResource(R.string.place_map)) }
                TextButton(onClick = { onChange(null) }) {
                    Text(stringResource(R.string.place_remove), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onChange(place.copy(name = name.trim())) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Öffnet die Karten-App des Handys. */
private fun Context.showOnMap(place: Place): Boolean {
    val point = "${place.latitude},${place.longitude}"
    val uri = Uri.parse("geo:$point?q=" + Uri.encode("$point(${place.name})"))
    return try {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
