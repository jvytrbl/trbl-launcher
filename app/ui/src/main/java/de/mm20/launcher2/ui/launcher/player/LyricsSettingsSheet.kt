package de.mm20.launcher2.ui.launcher.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.ui.R
import kotlin.math.roundToInt

/** Smoky glass, so that the lyrics above stay visible while the settings change */
private val SheetColor = Color(0xD917171B)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LyricsSettingsSheet(
    style: LyricsStyle,
    onChange: (LyricsStyle) -> Unit,
    onDismiss: () -> Unit,
    onOwnLyrics: () -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetColor,
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.2f),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.4f)) },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.player_lyrics_settings),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onChange(LyricsStyle()) }, enabled = style != LyricsStyle()) {
                    Text(stringResource(R.string.player_lyrics_reset), color = Color.White)
                }
            }

            Preview(style, Modifier.padding(vertical = 16.dp))

            GlassButton(stringResource(R.string.lyrics_own_change), onOwnLyrics, Modifier.fillMaxWidth().padding(bottom = 16.dp))

            Setting(
                label = stringResource(R.string.player_lyrics_text_size),
                value = style.textScale,
                range = LyricsStyle.TextScales,
                steps = 11,
                onValueChange = { onChange(style.copy(textScale = it)) },
            )

            Text(
                stringResource(R.string.player_lyrics_font),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (font in LyricsFont.entries) {
                    val family = remember(font) { font.family() }
                    FilterChip(
                        selected = style.font == font,
                        onClick = { onChange(style.copy(font = font)) },
                        label = {
                            Text(
                                stringResource(font.label()),
                                fontFamily = family ?: MaterialTheme.typography.labelLarge.fontFamily,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = Color.White.copy(alpha = 0.85f),
                            selectedContainerColor = Color.White.copy(alpha = 0.22f),
                            selectedLabelColor = Color.White,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = style.font == font,
                            borderColor = Color.White.copy(alpha = 0.3f),
                            selectedBorderColor = Color.White.copy(alpha = 0.6f),
                            selectedBorderWidth = 1.dp,
                        ),
                    )
                }
            }

            Setting(
                label = stringResource(R.string.player_lyrics_glow),
                value = style.glow,
                range = LyricsStyle.GlowRange,
                steps = 7,
                onValueChange = { onChange(style.copy(glow = it)) },
                modifier = Modifier.padding(top = 12.dp),
            )
            Setting(
                label = stringResource(R.string.player_lyrics_motion),
                value = style.motion,
                range = LyricsStyle.MotionRange,
                steps = 7,
                onValueChange = { onChange(style.copy(motion = it)) },
            )
        }
    }
}

/** A lyric line in the chosen style, for the cover page, where the lyrics are covered by the sheet */
@Composable
private fun Preview(style: LyricsStyle, modifier: Modifier) {
    val family = remember(style.font) { style.font.family() }
    val blur = with(LocalDensity.current) { 12.dp.toPx() } * style.glow.coerceAtLeast(1f)
    val fontSize = 26.sp * style.textScale
    Text(
        text = stringResource(R.string.player_lyrics_preview),
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp),
        style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = fontSize,
            lineHeight = fontSize * 1.25f,
            fontWeight = FontWeight.Bold,
            shadow = if (style.glow < 0.02f) null else Shadow(
                Color.White.copy(alpha = style.glow.coerceAtMost(1f) * 0.6f), blurRadius = blur
            ),
        ).let { if (family != null) it.copy(fontFamily = family) else it },
        color = Color.White,
        maxLines = 2,
    )
}

@Composable
private fun Setting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                if (value < 0.01f) stringResource(R.string.player_lyrics_off)
                else "${(value * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.75f),
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                activeTickColor = Color.Black.copy(alpha = 0.3f),
                inactiveTickColor = Color.White.copy(alpha = 0.4f),
            ),
        )
    }
}

private fun LyricsFont.label(): Int = when (this) {
    LyricsFont.Launcher -> R.string.player_lyrics_font_launcher
    LyricsFont.GoogleSans -> R.string.player_lyrics_font_google_sans
    LyricsFont.Rounded -> R.string.player_lyrics_font_rounded
    LyricsFont.System -> R.string.player_lyrics_font_system
    LyricsFont.Serif -> R.string.player_lyrics_font_serif
    LyricsFont.Mono -> R.string.player_lyrics_font_mono
}
