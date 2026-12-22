package com.example.sprach_tagebuch.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.example.sprach_tagebuch.data.ColorTheme
import com.example.sprach_tagebuch.data.Mood

/** Die Farben, in denen sich die Farbthemen unterscheiden. */
private class Tones(
    val main: Long,
    val container: Long,
    val onContainer: Long,
    val darkMain: Long,
    val darkOnMain: Long,
    val darkContainer: Long,
    /** Papierton im hellen Aussehen, von der Fläche bis zur kräftigsten Stufe. */
    val paper: Long,
    val paperMid: Long,
    val paperStrong: Long,
    /** Nachtton im dunklen Aussehen. */
    val night: Long,
    val nightMid: Long,
    val nightStrong: Long,
)

private fun tones(theme: ColorTheme) = when (theme) {
    ColorTheme.FOREST -> Tones(
        0xFF1F5A54, 0xFFCFE6E1, 0xFF0B332F, 0xFF9CD1C8, 0xFF07372F, 0xFF1F4E4A,
        0xFFFBF7F0, 0xFFF3EDE2, 0xFFE9E2D5, 0xFF171614, 0xFF24221F, 0xFF383530,
    )
    ColorTheme.SEA -> Tones(
        0xFF1D5380, 0xFFD0E4F5, 0xFF0A2C48, 0xFF9CCAF0, 0xFF08304F, 0xFF1E476B,
        0xFFF5F8FB, 0xFFE9EFF5, 0xFFDBE4EC, 0xFF12161A, 0xFF1D2328, 0xFF313A42,
    )
    ColorTheme.BERRY -> Tones(
        0xFF8A2F5B, 0xFFF9D9E6, 0xFF4A0F2C, 0xFFF3AECB, 0xFF4F1231, 0xFF6B2747,
        0xFFFDF6F8, 0xFFF6EAEF, 0xFFECDDE4, 0xFF1A1417, 0xFF281F23, 0xFF3F3238,
    )
    ColorTheme.SAND -> Tones(
        0xFF8A5A1F, 0xFFF7E0BE, 0xFF452A06, 0xFFECC48A, 0xFF472A04, 0xFF634217,
        0xFFFCF7EE, 0xFFF5ECDC, 0xFFEBDFC9, 0xFF191612, 0xFF27221B, 0xFF3E372C,
    )
}

fun colorsFor(theme: ColorTheme, dark: Boolean): ColorScheme {
    val t = tones(theme)
    return if (dark) {
        darkColorScheme(
            primary = Color(t.darkMain),
            onPrimary = Color(t.darkOnMain),
            primaryContainer = Color(t.darkContainer),
            onPrimaryContainer = Color(t.container),
            secondary = Color(0xFFDFC3A2),
            onSecondary = Color(0xFF3B2912),
            secondaryContainer = Color(t.nightStrong),
            onSecondaryContainer = Color(t.container),
            tertiary = Color(0xFFF3A986),
            onTertiary = Color(0xFF4A1C08),
            tertiaryContainer = Color(0xFF70341A),
            onTertiaryContainer = Color(0xFFFBDDCF),
            background = Color(t.night),
            onBackground = Color(0xFFEAE4DA),
            surface = Color(t.night),
            onSurface = Color(0xFFEAE4DA),
            surfaceVariant = Color(t.nightStrong),
            onSurfaceVariant = Color(0xFFCAC3B7),
            surfaceContainerLowest = Color(t.nightMid),
            surfaceContainerLow = Color(t.nightMid),
            surfaceContainer = Color(t.nightMid),
            surfaceContainerHigh = Color(t.nightMid),
            surfaceContainerHighest = Color(t.nightStrong),
            outline = Color(0xFF938C80),
            outlineVariant = Color(t.nightStrong),
        )
    } else {
        lightColorScheme(
            primary = Color(t.main),
            onPrimary = Color.White,
            primaryContainer = Color(t.container),
            onPrimaryContainer = Color(t.onContainer),
            secondary = Color(0xFF7A5C3E),
            onSecondary = Color.White,
            secondaryContainer = Color(t.container),
            onSecondaryContainer = Color(t.onContainer),
            tertiary = Color(0xFFB4532A),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFBDDCF),
            onTertiaryContainer = Color(0xFF4A1C08),
            background = Color(t.paper),
            onBackground = Color(0xFF22211E),
            surface = Color(t.paper),
            onSurface = Color(0xFF22211E),
            surfaceVariant = Color(t.paperStrong),
            onSurfaceVariant = Color(0xFF59544B),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(t.paper),
            surfaceContainer = Color(t.paperMid),
            surfaceContainerHigh = Color(t.paperMid),
            surfaceContainerHighest = Color(t.paperStrong),
            outline = Color(0xFF8A8377),
            outlineVariant = Color(t.paperStrong),
        )
    }
}

/** Zarte Kartenfarbe zur Stimmung. */
fun moodTint(mood: Mood, dark: Boolean) = Color(
    when (mood) {
        Mood.HAPPY -> if (dark) 0xFF463C1C else 0xFFFFF2CC
        Mood.CALM -> if (dark) 0xFF25402C else 0xFFDDF0E1
        Mood.THOUGHTFUL -> if (dark) 0xFF383052 else 0xFFE8E3F7
        Mood.SAD -> if (dark) 0xFF22384F else 0xFFDCE9F7
        Mood.ANGRY -> if (dark) 0xFF522A22 else 0xFFFBE0D9
    },
)
