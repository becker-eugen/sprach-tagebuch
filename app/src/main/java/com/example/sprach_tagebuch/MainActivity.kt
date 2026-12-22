package com.example.sprach_tagebuch

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import com.example.sprach_tagebuch.data.Appearance
import com.example.sprach_tagebuch.ui.DiaryScreen
import com.example.sprach_tagebuch.ui.theme.SprachTagebuchTheme
import com.example.sprach_tagebuch.ui.theme.colorsFor

class MainActivity : ComponentActivity() {
    private val model: DiaryViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext((newBase.applicationContext as DiaryApp).settings.localized(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = when (model.appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            // Uhrzeit und Symbole am Bildschirmrand müssen zum gewählten Aussehen passen.
            val colorTheme = model.colorTheme
            LaunchedEffect(dark, colorTheme) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
                window.setBackgroundDrawable(colorsFor(colorTheme, dark).background.toArgb().toDrawable())
            }
            SprachTagebuchTheme(darkTheme = dark, colorTheme = colorTheme) {
                DiaryScreen(
                    model = model,
                    settings = (application as DiaryApp).settings,
                    onLanguageChanged = ::recreate,
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Beim Drehen des Handys laufen Diktat und Aufnahme weiter.
        if (!isChangingConfigurations) model.pauseAndSave()
    }
}
