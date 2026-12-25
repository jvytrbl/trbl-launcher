package de.mm20.launcher2.ui.launcher.player

import de.mm20.launcher2.ui.glass.GlassStyle
import kotlin.math.roundToInt
import androidx.compose.ui.layout.layout
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.music.Lyrics
import de.mm20.launcher2.ui.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** How long the list stays where the user has scrolled to */
private const val ScrollPause = 4000L
private const val DimAlpha = 0.5f

/** Size of the lines around the current one, in the centred layout */
private const val CenteredScale = 0.75f

/**
 * Lyrics that follow [position]. The current line stays at [focus], a fraction of the height.
 *
 * [position] is only read while drawing or in derived states, because it changes in every frame.
 */
@Composable
internal fun LyricsList(
    lyrics: Lyrics,
    position: () -> Long,
    fontSize: TextUnit,
    focus: Float,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = 22.dp,
    bottomPadding: Dp = 0.dp,
    userScrollEnabled: Boolean = true,
    onLineClick: ((Lyrics.Line) -> Unit)? = null,
    /** Centred lines; the current one at [fontSize], the others smaller and fainter with distance */
    centered: Boolean = false,
) {
    BoxWithConstraints(modifier) {
        val currentPosition by rememberUpdatedState(position)
        val current by remember(lyrics) { derivedStateOf { lyrics.lineAt(currentPosition()) } }
        val listState = remember(lyrics) {
            LazyListState(lyrics.lineAt(position()).coerceAtLeast(0))
        }
        val isDragged by listState.interactionSource.collectIsDraggedAsState()
        var isBrowsing by remember(lyrics) { mutableStateOf(false) }
        LaunchedEffect(isDragged, lyrics) {
            if (isDragged) {
                isBrowsing = true
            } else if (isBrowsing) {
                delay(ScrollPause)
                isBrowsing = false
            }
        }
        LaunchedEffect(lyrics, current, isBrowsing) {
            if (!lyrics.isSynced || isBrowsing) return@LaunchedEffect
            val target = current.coerceAtLeast(0)
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty() || visible.none { abs(it.index - target) <= 1 }) {
                listState.animateScrollToItem(target)
            } else {
                // Same speed curve for short and long lines
                val item = visible.find { it.index == target }
                    ?: return@LaunchedEffect listState.animateScrollToItem(target)
                listState.animateScrollBy(item.offset.toFloat(), tween(550))
            }
        }

        val textMeasurer = rememberTextMeasurer()
        val lyricsStyle = LocalLyricsStyle.current
        val fontSize = fontSize * lyricsStyle.textScale
        val fontFamily = remember(lyricsStyle.font) { lyricsStyle.font.family() }
        val style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = fontSize,
            lineHeight = fontSize * 1.25f,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        ).let { if (fontFamily != null) it.copy(fontFamily = fontFamily) else it }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = userScrollEnabled,
            contentPadding = PaddingValues(
                top = maxHeight * focus,
                bottom = if (lyrics.isSynced) maxHeight * (1f - focus) else bottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            itemsIndexed(lyrics.lines) { index, line ->
                val isActive by remember(lyrics, index) {
                    derivedStateOf {
                        index == current ||
                                lyrics.isSynced && currentPosition().let { line.start <= it && it < line.end }
                    }
                }
                val distance = if (!lyrics.isSynced || isBrowsing || isActive) 0 else abs(index - current)
                LyricsLine(
                    line = line,
                    isSynced = lyrics.isSynced,
                    isActive = isActive,
                    distance = distance,
                    position = { currentPosition() },
                    style = if (line.isBackground) {
                        style.copy(fontSize = fontSize * 0.7f, lineHeight = fontSize * 0.875f)
                    } else style,
                    textMeasurer = textMeasurer,
                    onClick = onLineClick?.takeIf { lyrics.isSynced }?.let { { it(line) } },
                    modifier = Modifier.padding(horizontal = horizontalPadding),
                    centered = centered,
                )
            }
        }
    }
}

@Composable
private fun LyricsLine(
    line: Lyrics.Line,
    isSynced: Boolean,
    isActive: Boolean,
    distance: Int,
    position: () -> Long,
    style: TextStyle,
    textMeasurer: TextMeasurer,
    onClick: (() -> Unit)?,
    modifier: Modifier,
    centered: Boolean = false,
) {
    val activeness by animateFloatAsState(if (isActive) 1f else 0f, tween(350), label = "active")
    val visibility by animateFloatAsState(
        when {
            centered -> when {
                isActive || distance == 0 -> 1f
                distance == 1 -> 1f
                distance == 2 -> 0.75f
                distance == 3 -> 0.5f
                distance == 4 -> 0.28f
                else -> 0f
            }
            distance <= 1 -> 1f
            else -> (1f - (distance - 1) * 0.14f).coerceAtLeast(0.45f)
        },
        tween(500), label = "visibility",
    )
    // Blur is not available before Android 12
    val blur by animateFloatAsState(
        if (Build.VERSION.SDK_INT < 31) 0f
        // Many blurred lines cost a lot to draw: the centred lines only fade
        else if (centered) 0f
        else ((distance - 1) * 0.9f).coerceIn(0f, 3.6f),
        tween(500), label = "blur",
    )
    val alignEnd = line.isSecondSinger && !centered
    // A glow is a blur, calculated again in each frame
    val glowStrength = if (GlassStyle.isLight) 0f else LocalLyricsStyle.current.glow
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Centred: the current line large, the others smaller and closer together. Scaled
            // instead of set in another size, so that no line wraps differently as it grows.
            .then(
                if (!centered || !isSynced) Modifier else Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val scale = CenteredScale + (1f - CenteredScale) * activeness
                    val height = (placeable.height * scale).roundToInt()
                    layout(placeable.width, height) {
                        placeable.placeWithLayer(0, (height - placeable.height) / 2) {
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                }
            )
            .graphicsLayer {
                alpha = visibility
                val scale = 0.96f + 0.04f * activeness
                if (isSynced && !centered) {
                    scaleX = scale
                    scaleY = scale
                }
                transformOrigin = TransformOrigin(if (centered) 0.5f else if (alignEnd) 1f else 0f, 0.5f)
            }
            .then(
                if (blur > 0.1f) Modifier.blur(blur.dp, BlurredEdgeTreatment.Unbounded) else Modifier
            ),
        contentAlignment = if (centered) Alignment.Center else if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        // Centred lines further away are not visible
        val clickModifier = if (onClick != null && (!centered || distance <= 4)) {
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    onClickLabel = stringResource(R.string.player_play_from_here),
                    onClick = onClick,
                )
        } else Modifier

        if (line.isInterlude) {
            InterludeDots(line, position, activeness = { activeness }, clickModifier)
            return@Box
        }

        var layout by remember(line, style) { mutableStateOf<TextLayoutResult?>(null) }
        // Only read, and so calculated, while the line is active
        val words by remember(line, style) {
            derivedStateOf {
                layout?.takeIf { line.syllables.isNotEmpty() }
                    ?.let { splitWords(line, it, style, textMeasurer) }
                    .orEmpty()
            }
        }
        Text(
            text = line.text,
            color = Color.Transparent,
            style = style,
            textAlign = if (centered) TextAlign.Center else if (alignEnd) TextAlign.End else TextAlign.Start,
            onTextLayout = { layout = it },
            // Drawn outside of the click area, which would cut off the glow
            modifier = Modifier.drawWithContent {
                drawContent()
                val result = layout ?: return@drawWithContent
                if (activeness > 0f && words.isNotEmpty()) {
                    val now = position()
                    for (word in words) drawWord(word, now, activeness, if (isActive) 1f else activeness, glowStrength)
                } else if (!isSynced) {
                    drawText(result, color = Color.White, alpha = 0.92f)
                } else {
                    drawText(
                        result,
                        color = Color.White,
                        alpha = DimAlpha + (1f - DimAlpha) * activeness,
                        shadow = glow(activeness * 0.45f * glowStrength),
                    )
                }
            }.then(clickModifier),
        )
    }
}

/** A part of a line that is drawn at once. Several syllables can belong to it. */
private class Word(
    val layout: TextLayoutResult,
    val topLeft: Offset,
    val start: Long,
    val end: Long,
    val isRtl: Boolean,
    /** Fraction of the width at the end of each syllable, and its times */
    val syllables: List<Triple<Float, Long, Long>>,
) {
    fun progress(position: Long): Float {
        var previous = 0f
        for ((edge, start, end) in syllables) {
            if (position < start) return previous
            if (position < end) return previous + (edge - previous) * (position - start) / (end - start)
            previous = edge
        }
        return 1f
    }
}

private fun splitWords(
    line: Lyrics.Line,
    layout: TextLayoutResult,
    style: TextStyle,
    textMeasurer: TextMeasurer,
): List<Word> {
    val groups = mutableListOf<MutableList<Pair<Int, Lyrics.Syllable>>>()
    var offset = 0
    var isNewWord = true
    for (syllable in line.syllables) {
        if (isNewWord) groups += mutableListOf<Pair<Int, Lyrics.Syllable>>()
        groups.last() += offset to syllable
        offset += syllable.text.length
        isNewWord = syllable.text.endsWith(' ')
    }
    return groups.flatMap { group ->
        val (lastOffset, last) = group.last()
        val end = lastOffset + last.text.trimEnd().length
        // Languages without spaces can have line breaks between syllables
        val isBroken = layout.getLineForOffset(group.first().first) !=
                layout.getLineForOffset((end - 1).coerceAtLeast(0))
        if (isBroken) group.map { listOf(it) } else listOf(group)
    }.mapNotNull { group ->
        val text = group.joinToString("") { it.second.text }.trimEnd()
        if (text.isEmpty()) return@mapNotNull null
        val start = group.first().first
        val box = layout.getBoundingBox(start)
        val lastBox = layout.getBoundingBox(start + text.length - 1)
        val textLine = layout.getLineForOffset(start)
        val wordLayout = textMeasurer.measure(text, style, softWrap = false, maxLines = 1)
        var length = 0
        Word(
            layout = wordLayout,
            topLeft = Offset(
                minOf(box.left, lastBox.left),
                layout.getLineBaseline(textLine) - wordLayout.firstBaseline,
            ),
            start = group.first().second.start,
            end = group.last().second.end,
            isRtl = layout.getBidiRunDirection(start) == ResolvedTextDirection.Rtl,
            syllables = group.map { (_, syllable) ->
                length += syllable.text.length
                val edge = (length.toFloat() / text.length).coerceAtMost(1f)
                Triple(edge, syllable.start, syllable.end)
            },
        )
    }
}

/** @param brightness of what is sung: at once when the line begins, or its first word would look late */
private fun DrawScope.drawWord(word: Word, position: Long, activeness: Float, brightness: Float, glowStrength: Float) {
    val duration = (word.end - word.start).coerceAtLeast(1)
    val time = ((position - word.start).toFloat() / duration).coerceIn(0f, 1f)
    val sung = Color.White.copy(alpha = DimAlpha + (1f - DimAlpha) * brightness)
    val unsung = Color.White.copy(alpha = DimAlpha)
    // Long notes glow more
    val glow = sin(time * PI).toFloat() * (0.35f + duration / 1500f).coerceAtMost(1f) * activeness * glowStrength
    val lift = -2.5.dp.toPx() * (1f - (1f - time) * (1f - time)) * activeness
    val topLeft = word.topLeft + Offset(0f, lift)
    when (val progress = word.progress(position)) {
        0f -> drawText(word.layout, unsung, topLeft)
        1f -> drawText(word.layout, sung, topLeft, shadow = glow(glow))
        else -> {
            val width = word.layout.size.width.toFloat()
            val softness = 14.dp.toPx()
            val edge = progress * (width + softness * 2) - softness
            val brush = if (word.isRtl) {
                Brush.horizontalGradient(
                    listOf(unsung, sung), width - edge - softness, width - edge + softness
                )
            } else {
                Brush.horizontalGradient(listOf(sung, unsung), edge - softness, edge + softness)
            }
            drawText(word.layout, brush, topLeft, shadow = glow(glow))
        }
    }
}

private fun DrawScope.glow(strength: Float): Shadow? =
    if (strength < 0.02f) null
    // Above 1, the glow spreads further instead of getting more opaque
    else Shadow(
        Color.White.copy(alpha = strength.coerceAtMost(1f) * 0.8f),
        blurRadius = 12.dp.toPx() * strength.coerceAtLeast(1f),
    )

/** Three dots that fill up during a pause */
@Composable
private fun InterludeDots(
    line: Lyrics.Line,
    position: () -> Long,
    activeness: () -> Float,
    modifier: Modifier,
) {
    Box(
        modifier
            .size(72.dp, 32.dp)
            .drawBehind {
                val progress = (position() - line.start).toFloat() /
                        (line.end - line.start).coerceAtLeast(1) * 3f
                val radius = 5.dp.toPx()
                repeat(3) { i ->
                    val fill = (progress - i).coerceIn(0f, 1f) * activeness()
                    drawCircle(
                        color = Color.White.copy(alpha = 0.3f + 0.7f * fill),
                        radius = radius * (1f + 0.25f * fill),
                        center = Offset(radius * 1.3f + i * 20.dp.toPx(), size.height / 2f),
                    )
                }
            }
    )
}

/**
 * Waits for the next moment to move the lyrics: about 40 times a second, enough for the
 * word glow, instead of every refresh of the screen.
 */
internal suspend fun followFrame() {
    // Slow phones get 20, and time for everything else
    kotlinx.coroutines.delay(if (GlassStyle.isLight) 44 else 24)
    androidx.compose.runtime.withFrameNanos { }
}
