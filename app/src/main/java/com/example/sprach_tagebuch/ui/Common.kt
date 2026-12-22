package com.example.sprach_tagebuch.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.data.DiaryEntry
import com.example.sprach_tagebuch.data.DiaryRepository
import com.example.sprach_tagebuch.data.Mood
import com.example.sprach_tagebuch.data.videoFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ActionIcon(@DrawableRes icon: Int, @StringRes label: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

/** Zeigt ein gespeichertes Bild oder den Anfang eines Videos und lädt nur so groß wie nötig. */
@Composable
fun StoredImage(
    file: File,
    maxEdge: Int,
    modifier: Modifier,
    scale: ContentScale = ContentScale.Crop,
    video: Boolean = false,
) {
    val label = stringResource(if (video) R.string.video else R.string.picture)
    val bitmap by produceState<ImageBitmap?>(null, file, maxEdge) {
        value = withContext(Dispatchers.IO) {
            if (video) return@withContext videoFrame(file, maxEdge)?.asImageBitmap()
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            options.inSampleSize = DiaryRepository.sampleSize(options.outWidth, options.outHeight, maxEdge)
            options.inJustDecodeBounds = false
            BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        bitmap?.let {
            // Beim Video trägt das Symbol den Namen, denn ein Standbild gibt es nicht immer.
            Image(it, contentDescription = label.takeUnless { video }, Modifier.matchParentSize(), contentScale = scale)
        }
        if (video) {
            Icon(
                painterResource(R.drawable.ic_play),
                contentDescription = label,
                Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(10.dp),
                tint = Color.White,
            )
        }
    }
}

@Composable
fun ConfirmDelete(@StringRes title: Int, @StringRes text: Int? = null, onDismiss: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = text?.let { { Text(stringResource(it)) } },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onDelete() }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Führt etwas mit dem Mikrofon aus und fragt vorher bei Bedarf nach der Erlaubnis. */
@Composable
fun rememberMicrophone(onDenied: () -> Unit): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pending?.invoke() else onDenied()
        pending = null
    }
    return { action ->
        val permission = Manifest.permission.RECORD_AUDIO
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            pending = action
            launcher.launch(permission)
        }
    }
}

fun Context.attachmentNote(entry: DiaryEntry): String? = listOfNotNull(
    entry.images.size.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.images, it, it) },
    entry.videos.size.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.videos, it, it) },
    entry.memos.size.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.memos, it, it) },
).joinToString(", ").ifEmpty { null }

val Mood.label: Int
    @StringRes get() = when (this) {
        Mood.HAPPY -> R.string.mood_happy
        Mood.CALM -> R.string.mood_calm
        Mood.THOUGHTFUL -> R.string.mood_thoughtful
        Mood.SAD -> R.string.mood_sad
        Mood.ANGRY -> R.string.mood_angry
    }

/** Zusatz im Text-Export: Standort, Stimmung, Schlagwörter und Anhänge. */
fun Context.exportNote(entry: DiaryEntry): String? = listOfNotNull(
    entry.entry.place?.let { getString(R.string.place_note, it.name) },
    entry.entry.mood?.let { getString(R.string.mood_note, getString(it.label)) },
    entry.entry.tags.takeIf { it.isNotEmpty() }?.let { getString(R.string.tags_note, it.joinToString(", ")) },
    attachmentNote(entry),
).joinToString(", ").ifEmpty { null }

/** Öffnet das Teilen-Menü. Sehr lange Texte gehen als Datei mit, weil Android sie sonst ablehnt. */
fun Context.shareText(text: String, title: String): Boolean {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
    if (text.length <= 100_000) {
        intent.putExtra(Intent.EXTRA_TEXT, text)
    } else {
        val file = File(cacheDir, "export").apply { mkdirs() }.resolve("tagebuch.txt")
        file.writeText(text)
        attach(intent, file)
    }
    return choose(intent, title)
}

/** Teilt eine PDF-Datei aus dem Export-Ordner zusammen mit [text] und [videos], jeweils Datei und Name. */
fun Context.sharePdf(file: File, videos: List<Pair<File, String>>, text: String, title: String): Boolean {
    if (videos.isNotEmpty()) {
        val uris = ArrayList(
            listOf(FileProvider.getUriForFile(this, "$packageName.files", file)) +
                videos.map { (video, name) -> FileProvider.getUriForFile(this, "$packageName.files", video, name) },
        )
        val several = Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putExtra(Intent.EXTRA_TEXT, text)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Nur was hier steht, darf die andere App lesen.
        several.clipData = ClipData.newRawUri(null, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        return choose(several, title)
    }
    val intent = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_TEXT, text)
    attach(intent, file)
    return choose(intent, title)
}

private fun Context.attach(intent: Intent, file: File) {
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    intent.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(null, uri)
}

private fun Context.choose(intent: Intent, title: String): Boolean = try {
    startActivity(Intent.createChooser(intent, title))
    true
} catch (_: ActivityNotFoundException) {
    false
}
