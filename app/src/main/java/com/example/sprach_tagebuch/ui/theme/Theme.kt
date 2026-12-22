package com.example.sprach_tagebuch.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.sprach_tagebuch.data.ColorTheme

/** Ob gerade das dunkle Aussehen gilt, egal ob vom Handy oder in der App gewählt. */
val LocalDark = staticCompositionLocalOf { false }

@Composable
fun SprachTagebuchTheme(darkTheme: Boolean, colorTheme: ColorTheme, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDark provides darkTheme) {
        MaterialTheme(
            colorScheme = colorsFor(colorTheme, darkTheme),
            typography = Typography,
            content = content,
        )
    }
}
