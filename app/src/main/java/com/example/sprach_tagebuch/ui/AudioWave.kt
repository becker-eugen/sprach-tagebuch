package com.example.sprach_tagebuch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.delay

private const val BARS = 40

/** Balken, die mit der Stimme mitgehen; das Neueste steht rechts. */
@Composable
fun AudioWave(level: () -> Float, modifier: Modifier = Modifier) {
    var history by remember { mutableStateOf(List(BARS) { 0f }) }
    val color = LocalContentColor.current
    LaunchedEffect(Unit) {
        while (true) {
            // Etwas nachklingen lassen, damit die Welle ruhig statt zappelig wirkt.
            history = history.drop(1) + maxOf(level(), history.last() * 0.6f)
            delay(70)
        }
    }
    Canvas(modifier) {
        val step = size.width / BARS
        val width = step * 0.55f
        history.forEachIndexed { index, value ->
            val height = (size.height * value).coerceAtLeast(width)
            drawRoundRect(
                color = color,
                topLeft = Offset(index * step + (step - width) / 2, (size.height - height) / 2),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2),
                alpha = 0.35f + 0.65f * index / BARS,
            )
        }
    }
}
