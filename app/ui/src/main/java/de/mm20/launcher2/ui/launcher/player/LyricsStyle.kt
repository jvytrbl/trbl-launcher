package de.mm20.launcher2.ui.launcher.player

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.edit
import de.mm20.launcher2.ui.theme.typography.fontfamily.GoogleSansFlex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LyricsFont {
    /** The font of the launcher theme */
    Launcher,
    GoogleSans,
    Rounded,
    System,
    Serif,
    Mono,
}

/** How the lyrics look. Each value is 1 by default; 0 turns glow and motion off. */
@Immutable
data class LyricsStyle(
    val textScale: Float = 1f,
    val font: LyricsFont = LyricsFont.Launcher,
    val glow: Float = 1f,
    val motion: Float = 1f,
) {
    companion object {
        val TextScales = 0.8f..1.4f
        val GlowRange = 0f..2f
        val MotionRange = 0f..2f
    }
}

/** Null for the font of the launcher theme */
internal fun LyricsFont.family(): FontFamily? = when (this) {
    LyricsFont.Launcher -> null
    LyricsFont.GoogleSans -> GoogleSansFlex(emptyMap())
    // Google Sans Flex can round its corners
    LyricsFont.Rounded -> GoogleSansFlex(mapOf("ROND" to 100f))
    LyricsFont.System -> FontFamily.SansSerif
    LyricsFont.Serif -> FontFamily.Serif
    LyricsFont.Mono -> FontFamily.Monospace
}

internal val LocalLyricsStyle = staticCompositionLocalOf { LyricsStyle() }

/** Kept on the phone only. Shared by the player and its settings. */
internal class LyricsStyleStore private constructor(context: Context) {
    private val preferences = context.getSharedPreferences("lyrics_style", Context.MODE_PRIVATE)

    private val _style = MutableStateFlow(read())
    val style: StateFlow<LyricsStyle> = _style.asStateFlow()

    fun update(transform: (LyricsStyle) -> LyricsStyle) {
        val style = transform(_style.value).let {
            it.copy(
                textScale = it.textScale.coerceIn(LyricsStyle.TextScales),
                glow = it.glow.coerceIn(LyricsStyle.GlowRange),
                motion = it.motion.coerceIn(LyricsStyle.MotionRange),
            )
        }
        _style.value = style
        preferences.edit {
            putFloat(KEY_TEXT_SCALE, style.textScale)
            putString(KEY_FONT, style.font.name)
            putFloat(KEY_GLOW, style.glow)
            putFloat(KEY_MOTION, style.motion)
        }
    }

    private fun read(): LyricsStyle {
        val default = LyricsStyle()
        return LyricsStyle(
            textScale = preferences.getFloat(KEY_TEXT_SCALE, default.textScale),
            font = preferences.getString(KEY_FONT, null)
                ?.let { name -> LyricsFont.entries.find { it.name == name } }
                ?: default.font,
            glow = preferences.getFloat(KEY_GLOW, default.glow),
            motion = preferences.getFloat(KEY_MOTION, default.motion),
        )
    }

    companion object {
        private const val KEY_TEXT_SCALE = "text_scale"
        private const val KEY_FONT = "font"
        private const val KEY_GLOW = "glow"
        private const val KEY_MOTION = "motion"

        @Volatile
        private var instance: LyricsStyleStore? = null

        fun get(context: Context): LyricsStyleStore = instance ?: synchronized(this) {
            instance ?: LyricsStyleStore(context.applicationContext).also { instance = it }
        }
    }
}
