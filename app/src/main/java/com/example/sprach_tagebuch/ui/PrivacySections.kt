package com.example.sprach_tagebuch.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.R
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
internal fun SmallHint(text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun LockSection(model: DiaryViewModel, onTurnOn: () -> Unit) {
    Heading(R.string.app_lock)
    SwitchRow(stringResource(R.string.app_lock_switch), model.appLock) { if (it) onTurnOn() else model.turnOffLock() }
    SmallHint(R.string.app_lock_hint)
}

@Composable
internal fun ReminderSection(model: DiaryViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    fun turnOn() {
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            model.changeReminder(true)
        } else {
            // Die Meldung läge sonst unsichtbar hinter dem Einstellungs-Blatt.
            onDismiss()
            model.message = R.string.reminder_blocked
        }
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turnOn() }

    Heading(R.string.reminder)
    SwitchRow(stringResource(R.string.reminder_switch), model.reminderOn) { on ->
        when {
            !on -> model.changeReminder(false)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED -> askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> turnOn()
        }
    }
    if (model.reminderOn) {
        val time = LocalTime.of(model.reminderMinutes / 60, model.reminderMinutes % 60)
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(currentLocale()))
        OutlinedButton(onClick = { choosingTime = true }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.reminder_time, time))
        }
        SmallHint(R.string.reminder_hint)
    }
    if (choosingTime) {
        TimeDialog(model.reminderMinutes, onDismiss = { choosingTime = false }) {
            choosingTime = false
            model.changeReminder(true, it)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minutes: Int, onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reminder_time_title)) },
        text = { TimePicker(state, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = { onChoose(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
