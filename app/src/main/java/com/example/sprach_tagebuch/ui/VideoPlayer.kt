package com.example.sprach_tagebuch.ui

import android.widget.VideoView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.text.formatDuration
import kotlinx.coroutines.delay
import java.io.File

/** Spielt ein Video ab, mit Pause und Regler zum Springen. */
@Composable
internal fun VideoPlayer(file: File, modifier: Modifier, onError: () -> Unit) {
    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(true) }
    var position by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }

    LaunchedEffect(playing, duration) {
        while (playing && duration > 0) {
            delay(200)
            val video = view ?: break
            // Im Hintergrund gibt Android das Video frei, dann bleibt die letzte Stelle gemerkt.
            if (video.isPlaying) position = video.currentPosition else playing = false
        }
    }

    Column(modifier.navigationBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        // Kommt auch nach der Rückkehr aus dem Hintergrund, dann geht es an der alten Stelle weiter.
                        setOnPreparedListener {
                            duration = it.duration.coerceAtLeast(0)
                            seekTo(position)
                            if (playing) start()
                        }
                        setOnCompletionListener {
                            playing = false
                            position = 0
                            seekTo(0)
                        }
                        setOnErrorListener { _, _, _ -> onError(); true }
                        setVideoPath(file.path)
                        view = this
                    }
                },
                onRelease = { it.stopPlayback() },
            )
        }
        Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(
                if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                if (playing) R.string.pause else R.string.play,
            ) {
                playing = !playing
                if (playing) view?.start() else view?.pause()
            }
            val label = stringResource(R.string.video_position)
            Slider(
                value = position.toFloat().coerceAtMost(duration.toFloat()),
                onValueChange = {
                    position = it.toInt()
                    view?.seekTo(position)
                },
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
                enabled = duration > 0,
                valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                // Der Hintergrund ist in jedem Farbthema schwarz.
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                ),
            )
            Text(
                "${formatDuration(position.toLong())} / ${formatDuration(duration.toLong())}",
                Modifier.padding(start = 12.dp),
            )
        }
    }
}
