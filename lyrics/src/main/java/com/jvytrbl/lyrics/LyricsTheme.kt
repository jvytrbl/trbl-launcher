package com.jvytrbl.lyrics

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.jvytrbl.lyrics.player.GoogleSansFlex

private val Colors = darkColorScheme(
    primary = Color.White, onPrimary = Color(0xFF17171B),
    background = Color(0xFF101116), onBackground = Color.White,
    surface = Color(0xFF17171B), onSurface = Color.White,
)

private val Type = Typography().run {
    val family = GoogleSansFlex(emptyMap())
    fun TextStyle.own() = copy(fontFamily = family)
    copy(
        displayLarge = displayLarge.own(), displayMedium = displayMedium.own(), displaySmall = displaySmall.own(),
        headlineLarge = headlineLarge.own(), headlineMedium = headlineMedium.own(), headlineSmall = headlineSmall.own(),
        titleLarge = titleLarge.own(), titleMedium = titleMedium.own(), titleSmall = titleSmall.own(),
        bodyLarge = bodyLarge.own(), bodyMedium = bodyMedium.own(), bodySmall = bodySmall.own(),
        labelLarge = labelLarge.own(), labelMedium = labelMedium.own(), labelSmall = labelSmall.own(),
    )
}

/** Always dark: the lyrics are white on the colours of the cover */
@Composable
fun LyricsTheme(content: @Composable () -> Unit) = MaterialTheme(Colors, typography = Type, content = content)
