package de.mm20.launcher2.ui.launcher.widgets.music

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.ui.R

private val CoverSize = 148.dp
private val CoverShape = RoundedCornerShape(18.dp)

/** Now playing card with a large cover and round glass buttons */
@Composable
internal fun MusicCard(
    title: String,
    artist: String,
    albumArt: Bitmap?,
    isPlaying: Boolean,
    position: Long?,
    duration: Long?,
    onSeek: ((Long) -> Unit)?,
    onPrevious: (() -> Unit)?,
    onTogglePause: () -> Unit,
    onNext: (() -> Unit)?,
    onCoverClick: () -> Unit,
    onCoverLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val openPlayer = stringResource(R.string.music_widget_open_player)
        Box(
            modifier = coverModifier
                .size(CoverSize)
                .clip(CoverShape)
                .combinedClickable(onClick = onCoverClick, onLongClick = onCoverLongClick)
                .semantics { contentDescription = openPlayer },
        ) {
            Crossfade(albumArt, label = "cover") { art ->
                if (art != null) {
                    MusicCover(art)
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(LocalContentColor.current.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.music_note_48px),
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                        )
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                // Taller than the cover if the text needs it, for example with a large font size
                .heightIn(min = CoverSize)
                .padding(top = 2.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                val textModifier =
                    if (isPlaying) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier
                Text(
                    text = title,
                    modifier = textModifier,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = if (artist.isEmpty()) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.isNotEmpty()) Text(
                    text = artist,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .then(textModifier),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalContentColor.current.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column {
                    Progress(position, duration, onSeek)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onPrevious != null) {
                            GlassButton(
                                icon = PreviousIcon,
                                label = stringResource(R.string.music_widget_previous_track),
                                size = 48.dp,
                                iconSize = 23.dp,
                                onClick = onPrevious,
                            )
                        }
                        GlassButton(
                            icon = if (isPlaying) PauseIcon else PlayIcon,
                            label = stringResource(
                                if (isPlaying) R.string.music_widget_pause else R.string.music_widget_play
                            ),
                            size = 58.dp,
                            iconSize = 27.dp,
                            onClick = onTogglePause,
                        )
                        if (onNext != null) {
                            GlassButton(
                                icon = NextIcon,
                                label = stringResource(R.string.music_widget_next_track),
                                size = 48.dp,
                                iconSize = 23.dp,
                                onClick = onNext,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MusicCover(art: Bitmap) {
    Image(
        bitmap = remember(art) { art.asImageBitmap() },
        contentDescription = null,
        modifier = Modifier
            .size(CoverSize)
            .clip(CoverShape),
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun Progress(position: Long?, duration: Long?, onSeek: ((Long) -> Unit)?) {
    val hasProgress = position != null && duration != null && duration > 0
    if (!hasProgress || onSeek == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            ProgressTrack {
                if (hasProgress) position.toFloat() / duration else 0f
            }
        }
        return
    }

    // Shown instead of the position until the player reports the new one
    var seekPosition by remember { mutableStateOf<Float?>(null) }
    var isSeeking by remember { mutableStateOf(false) }
    LaunchedEffect(position) {
        if (!isSeeking) seekPosition = null
    }
    val state = rememberSliderState(
        value = position.toFloat().coerceIn(0f, duration.toFloat()),
        trackRange = 0f..duration.toFloat(),
    )
    SideEffect {
        state.value = (seekPosition ?: position.toFloat()).coerceIn(0f, duration.toFloat())
    }
    Slider(
        state = state,
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp),
        onValueChange = {
            state.value = it
            seekPosition = it
            isSeeking = true
        },
        onValueChangeFinished = {
            isSeeking = false
            seekPosition?.let { onSeek(it.toLong()) }
        },
        thumb = {},
        track = { ProgressTrack { it.value / duration } },
    )
}

@Composable
private fun ProgressTrack(progress: () -> Float) {
    val color = LocalContentColor.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.32f))
            .drawBehind {
                drawRoundRect(
                    color = color,
                    size = Size(size.width * progress().coerceIn(0f, 1f), size.height),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
    )
}

@Composable
private fun GlassButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val color = LocalContentColor.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(color.copy(alpha = 0.7f), color.copy(alpha = 0.2f))
                ),
                shape = CircleShape,
            )
            .clickable(onClickLabel = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
    }
}

private fun playerIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 32.dp,
        defaultHeight = 32.dp,
        viewportWidth = 32f,
        viewportHeight = 32f,
    ).addPath(
        pathData = addPathNodes(pathData),
        fill = SolidColor(Color.Black),
        // Rounds the corners
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

private val PreviousIcon = playerIcon("Previous", "M16 7.5V24.5L3 16ZM29 7.5V24.5L16 16Z")
private val NextIcon = playerIcon("Next", "M16 7.5V24.5L29 16ZM3 7.5V24.5L16 16Z")
private val PlayIcon = playerIcon("Play", "M9 5V27L27 16Z")
private val PauseIcon = playerIcon("Pause", "M7.5 5H12.5V27H7.5ZM19.500 5H24.500V27H19.500Z")
