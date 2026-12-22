package com.example.sprach_tagebuch.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.sprach_tagebuch.DiaryViewModel
import com.example.sprach_tagebuch.DiaryViewModel.BackupState
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.text.formatDate
import java.time.LocalDate

private const val MIN_PASSWORD = 8

/** Steuert die Dialoge der Sicherung. Sie liegen über der Liste, nicht im Einstellungs-Blatt. */
class BackupActions(val create: () -> Unit, val restore: () -> Unit)

@Composable
fun rememberBackupActions(model: DiaryViewModel): BackupActions {
    var askNew by rememberSaveable { mutableStateOf(false) }
    var restoreFrom by rememberSaveable { mutableStateOf<Uri?>(null) }
    val createFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> if (uri != null) model.saveBackup(uri) else model.backupPassword = null }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }

    if (askNew) {
        NewPasswordDialog(onDismiss = { askNew = false }) {
            askNew = false
            model.backupPassword = it
            createFile.launch("Sprach-Tagebuch-${LocalDate.now()}.tagebuch")
        }
    }
    restoreFrom?.let { source -> RestoreDialog(model, source) { restoreFrom = null } }

    return remember(openFile) {
        BackupActions(create = { askNew = true }, restore = { openFile.launch(arrayOf("*/*")) })
    }
}

@Composable
internal fun BackupSection(model: DiaryViewModel, actions: BackupActions, onDismiss: () -> Unit) {
    val idle = model.backupState == BackupState.IDLE
    Heading(R.string.backup)
    Text(
        if (model.lastBackup == 0L) {
            stringResource(R.string.backup_never)
        } else {
            stringResource(R.string.backup_last, formatDate(model.lastBackup, currentLocale()))
        },
    )
    Text(
        stringResource(R.string.backup_hint),
        Modifier.padding(vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = { onDismiss(); actions.create() },
        enabled = idle,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.backup_create)) }
    OutlinedButton(
        onClick = { onDismiss(); actions.restore() },
        enabled = idle,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.backup_restore)) }
}

/** Hält den Bildschirm fest, solange gesichert wird. */
@Composable
fun BackupProgress(model: DiaryViewModel) {
    if (model.backupState != BackupState.SAVING) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.backup)) },
        text = { Working() },
        confirmButton = {},
    )
}

@Composable
private fun Working() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.backup_working))
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun PasswordField(value: String, label: Int, visible: Boolean, error: Int?, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it)) } },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ShowPassword(visible: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = visible, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = visible, onCheckedChange = null)
        Text(stringResource(R.string.password_show), Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun NewPasswordDialog(onDismiss: () -> Unit, onNext: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_create)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.password_warning), Modifier.padding(bottom = 8.dp))
                PasswordField(
                    password,
                    R.string.password,
                    visible,
                    R.string.password_short.takeIf { password.isNotEmpty() && password.length < MIN_PASSWORD },
                ) { password = it }
                PasswordField(
                    repeated,
                    R.string.password_repeat,
                    visible,
                    R.string.password_different.takeIf { repeated.isNotEmpty() && repeated != password },
                ) { repeated = it }
                ShowPassword(visible) { visible = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.length >= MIN_PASSWORD && password == repeated,
                onClick = { onNext(password) },
            ) { Text(stringResource(R.string.next)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun RestoreDialog(model: DiaryViewModel, source: Uri, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    val working = model.backupState == BackupState.RESTORING
    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text(stringResource(R.string.backup_restore)) },
        text = {
            if (working) {
                Working()
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.restore_hint), Modifier.padding(bottom = 8.dp))
                    PasswordField(password, R.string.password, visible, R.string.password_wrong.takeIf { wrong }) {
                        password = it
                        wrong = false
                    }
                    ShowPassword(visible) { visible = it }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !working && password.isNotEmpty(),
                onClick = { model.restoreBackup(source, password, onWrongPassword = { wrong = true }, onDone = onDismiss) },
            ) { Text(stringResource(R.string.restore)) }
        },
        dismissButton = {
            TextButton(enabled = !working, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
