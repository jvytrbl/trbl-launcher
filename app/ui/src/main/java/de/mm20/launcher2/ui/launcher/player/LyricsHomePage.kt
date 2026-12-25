package de.mm20.launcher2.ui.launcher.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import de.mm20.launcher2.ui.glass.GlassStyle
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.produceState
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.music.PlaybackClock
import de.mm20.launcher2.music.PlaybackState
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.launcher.widgets.music.MusicWidgetVM

/**
 * The lyrics page left of page 1, there while music plays or is paused: the song's lyrics
 * centred on its flowing cover colours, the current line large with the ones around it
 * smaller and fainter, and one slim pill of controls at the bottom.
 * @param active false while the page is off screen, so that nothing moves or redraws then
 * @param bottomPadding room kept free at the bottom, for the page dots
 */
@Composable
internal fun LyricsHomePage(
    active: Boolean,
    bottomPadding: Dp,
) {
    val controls: MusicWidgetVM = viewModel()
    val viewModel: PlayerVM = viewModel()
    val context = LocalContext.current
    val title by controls.title.collectAsStateWithLifecycle(null)
    val artist by controls.artist.collectAsStateWithLifecycle(null)
    val albumArt by controls.albumArt.collectAsStateWithLifecycle(null)
    val duration by controls.duration.collectAsStateWithLifecycle(null)
    val playbackState by controls.playbackState.collectAsStateWithLifecycle(PlaybackState.Stopped)
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val styleStore = remember(context) { LyricsStyleStore.get(context) }
    val style by styleStore.style.collectAsStateWithLifecycle()

    var clock by remember { mutableStateOf<PlaybackClock?>(null) }
    val reportedClock by viewModel.clock.collectAsStateWithLifecycle(null)
    LaunchedEffect(reportedClock) { clock = reportedClock }

    // Follows the song every frame, but only while the page is shown
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(clock, active) {
        val current = clock ?: return@LaunchedEffect
        position = current.currentPosition()
        if (!active) return@LaunchedEffect
        while (current.speed != 0f) {
            followFrame()
            position = current.currentPosition()
        }
    }

    CompositionLocalProvider(LocalLyricsStyle provides style) {
        LyricsHomeContent(
            title = title.orEmpty(),
            artist = artist.orEmpty(),
            albumArt = albumArt,
            lyrics = lyrics,
            playing = playbackState == PlaybackState.Playing,
            active = active,
            position = { position },
            duration = duration,
            bottomPadding = bottomPadding,
            onSeek = controls::seekTo,
            onRetry = viewModel::retryLyrics,
            onOpen = { PlayerActivity.open(context) },
            onPrevious = controls::skipPrevious,
            onTogglePause = controls::togglePause,
            onNext = controls::skipNext,
            onAddLyrics = { LyricsEditorActivity.open(context) },
        )
    }
}

@Composable
internal fun LyricsHomeContent(
    title: String,
    artist: String,
    albumArt: Bitmap?,
    lyrics: LyricsState,
    playing: Boolean,
    active: Boolean,
    position: () -> Long,
    duration: Long?,
    bottomPadding: Dp,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePause: () -> Unit,
    onNext: () -> Unit,
    onAddLyrics: () -> Unit = {},
) {
    val cover = remember(albumArt) { albumArt?.asImageBitmap() }
    val glow by produceState<Color?>(null, albumArt) {
        value = albumArt?.let { withContext(Dispatchers.Default) { glowColor(it) } }
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF17171B))
        ) {
            // Without movement it is kept as one picture, under the lyrics that do move
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy =
                            if (GlassStyle.isLight && active) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    }
            ) {
                AmbientBackground(albumArt, isMoving = active && playing, motion = LocalLyricsStyle.current.motion)

                // The cover's colour glows softly behind the current line
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val color = glow ?: return@drawBehind
                            drawRect(
                                Brush.radialGradient(
                                    0f to color.copy(alpha = 0.34f),
                                    0.5f to color.copy(alpha = 0.13f),
                                    1f to color.copy(alpha = 0f),
                                    radius = size.width * 0.62f,
                                )
                            )
                        }
                )
            }

            Text(
                text = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = top + 24.dp, start = 72.dp, end = 72.dp),
            )

            val lyricsTop = top + 56.dp
            // Lyrics without times cannot follow the song, until somebody has tapped along
            val canMatch = (lyrics as? LyricsState.Found)?.lyrics?.isSynced == false
            val lyricsBottom = bottomPadding + PillHeight + if (canMatch) 80.dp else 24.dp
            when (val state = lyrics) {
                is LyricsState.Found -> LyricsList(
                    lyrics = state.lyrics,
                    position = position,
                    fontSize = 40.sp,
                    focus = if (state.lyrics.isSynced) 0.5f else 0.1f,
                    horizontalPadding = 22.dp,
                    spacing = 20.dp,
                    onLineClick = { onSeek(it.start) },
                    centered = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = lyricsTop, bottom = lyricsBottom)
                        .fadeEdges(top = 56.dp, bottom = 56.dp),
                )

                else -> Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .then(
                            if (state == LyricsState.Error) Modifier.clickable(
                                role = Role.Button, onClick = onRetry
                            ) else Modifier
                        )
                ) { LyricsMessage(state, onAddLyrics) }
            }
            if ((lyrics as? LyricsState.Found)?.lyrics?.isOwn == true) {
                GlassButton(
                    null, onAddLyrics, icon = R.drawable.edit_24px, description = stringResource(R.string.lyrics_own_adjust),
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = top + 10.dp, end = 14.dp),
                )
            }
            if (canMatch) {
                GlassButton(
                    stringResource(R.string.lyrics_own_match),
                    onClick = onAddLyrics,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding + PillHeight + 28.dp),
                )
            }

            ControlPill(
                cover = cover,
                title = title,
                progress = duration?.takeIf { it > 0 }?.let { { (position().toFloat() / it).coerceIn(0f, 1f) } },
                playing = playing,
                onOpen = onOpen,
                onPrevious = onPrevious,
                onTogglePause = onTogglePause,
                onNext = onNext,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPadding + 12.dp),
            )
        }
    }
}

private val PillHeight = 64.dp

/** The average colour of the cover, bright enough to glow */
internal fun glowColor(cover: Bitmap): Color {
    val software = cover.copy(Bitmap.Config.ARGB_8888, false) ?: return Color.Transparent
    val small = Bitmap.createScaledBitmap(software, 8, 8, true)
    val pixels = IntArray(64).also { small.getPixels(it, 0, 8, 0, 0, 8, 8) }
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        pixels.sumOf { android.graphics.Color.red(it) } / 64,
        pixels.sumOf { android.graphics.Color.green(it) } / 64,
        pixels.sumOf { android.graphics.Color.blue(it) } / 64,
        hsv,
    )
    hsv[2] = hsv[2].coerceAtLeast(0.7f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
private fun ControlPill(
    cover: androidx.compose.ui.graphics.ImageBitmap?,
    title: String,
    progress: (() -> Float)?,
    playing: Boolean,
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(PillHeight / 2)
    Row(
        modifier
            .height(PillHeight)
            .clip(shape)
            .background(Color(0x6B140C24))
            .border(1.dp, Color.White.copy(alpha = 0.2f), shape)
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The cover and song open the full player
        Row(
            Modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(24.dp))
                .clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
            ) {
                if (cover != null) Image(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.width(110.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    if (progress != null) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress())
                                .background(Color.White)
                        )
                    }
                }
            }
        }
        PillButton(R.drawable.skip_previous_24px, stringResource(R.string.home_music_previous), 34.dp, onClick = onPrevious)
        PillButton(
            if (playing) R.drawable.pause_24px_filled else R.drawable.play_arrow_24px,
            stringResource(if (playing) R.string.home_music_pause else R.string.home_music_play),
            40.dp,
            filled = true,
            onClick = onTogglePause,
        )
        PillButton(R.drawable.skip_next_24px, stringResource(R.string.home_music_next), 34.dp, onClick = onNext)
    }
}

@Composable
private fun PillButton(icon: Int, label: String, size: Dp, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(Color.White.copy(alpha = 0.16f)) else Modifier)
            .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = Color.White, modifier = Modifier.size(size * 0.45f))
    }
}
