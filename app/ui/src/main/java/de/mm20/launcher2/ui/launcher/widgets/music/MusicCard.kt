package de.mm20.launcher2.ui.launcher.widgets.music

import android.content.pm.PackageManager
import android.content.res.Resources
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import de.mm20.launcher2.music.PlayMode
import de.mm20.launcher2.music.PlaybackDevice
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
    shuffleMode: PlayMode? = null,
    onToggleShuffle: () -> Unit = {},
    repeatMode: PlayMode? = null,
    onCycleRepeat: () -> Unit = {},
    playbackDevice: PlaybackDevice? = null,
    onDeviceClick: () -> Unit = {},
    playerPackage: String? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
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
                if (playbackDevice != null) {
                    DeviceIcon(playbackDevice, onClick = onDeviceClick)
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column {
                    Progress(position, duration, onSeek)
                    PlaybackControls(
                        isPlaying = isPlaying,
                        onPrevious = onPrevious,
                        onTogglePause = onTogglePause,
                        onNext = onNext,
                        shuffleMode = shuffleMode,
                        onToggleShuffle = onToggleShuffle,
                        repeatMode = repeatMode,
                        onCycleRepeat = onCycleRepeat,
                        playerPackage = playerPackage,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

/** Buttons shrink on narrow screens, and grow up to [maxScale] on wide ones. */
@Composable
internal fun PlaybackControls(
    isPlaying: Boolean,
    onPrevious: (() -> Unit)?,
    onTogglePause: () -> Unit,
    onNext: (() -> Unit)?,
    shuffleMode: PlayMode?,
    onToggleShuffle: () -> Unit,
    repeatMode: PlayMode?,
    onCycleRepeat: () -> Unit,
    playerPackage: String?,
    modifier: Modifier = Modifier,
    maxScale: Float = 1f,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val scale = (maxWidth / 250.dp).coerceAtMost(maxScale)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement =
                if (shuffleMode != null && repeatMode != null) Arrangement.SpaceBetween
                else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (shuffleMode != null) {
                PlayModeButton(
                    mode = shuffleMode,
                    icon = ShuffleIcon,
                    label = stringResource(R.string.music_widget_shuffle),
                    playerPackage = playerPackage,
                    scale = scale,
                    onClick = onToggleShuffle,
                )
            }
            if (onPrevious != null) {
                GlassButton(
                    icon = PreviousIcon,
                    label = stringResource(R.string.music_widget_previous_track),
                    size = 46.dp * scale,
                    onClick = onPrevious,
                )
            }
            GlassButton(
                icon = if (isPlaying) PauseIcon else PlayIcon,
                label = stringResource(
                    if (isPlaying) R.string.music_widget_pause else R.string.music_widget_play
                ),
                size = 58.dp * scale,
                onClick = onTogglePause,
            )
            if (onNext != null) {
                GlassButton(
                    icon = NextIcon,
                    label = stringResource(R.string.music_widget_next_track),
                    size = 46.dp * scale,
                    onClick = onNext,
                )
            }
            if (repeatMode != null) {
                PlayModeButton(
                    mode = repeatMode,
                    icon = if (repeatMode == PlayMode.Standard(PlayMode.State.One)) RepeatOneIcon else RepeatIcon,
                    label = stringResource(R.string.music_widget_repeat),
                    playerPackage = playerPackage,
                    scale = scale,
                    onClick = onCycleRepeat,
                )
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
internal fun Progress(position: Long?, duration: Long?, onSeek: ((Long) -> Unit)?) {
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
internal fun DeviceIcon(device: PlaybackDevice, size: Dp = 28.dp, onClick: () -> Unit) {
    val name = device.name ?: stringResource(
        when (device.type) {
            PlaybackDevice.Type.Phone -> R.string.music_widget_device_phone
            PlaybackDevice.Type.Headphones -> R.string.music_widget_device_headphones
            PlaybackDevice.Type.Bluetooth -> R.string.music_widget_device_bluetooth
            PlaybackDevice.Type.Speaker -> R.string.music_widget_device_speaker
            PlaybackDevice.Type.Remote -> R.string.music_widget_device_remote
        }
    )
    val description = stringResource(R.string.music_widget_playing_on, name)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(LocalContentColor.current.copy(alpha = 0.12f))
            .clickable(
                onClickLabel = stringResource(R.string.music_widget_switch_output),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = when (device.type) {
                PlaybackDevice.Type.Phone -> PhoneIcon
                PlaybackDevice.Type.Headphones, PlaybackDevice.Type.Bluetooth -> HeadphonesIcon
                PlaybackDevice.Type.Speaker, PlaybackDevice.Type.Remote -> SpeakerIcon
            },
            contentDescription = null,
            modifier = Modifier.size(size * 0.57f),
            tint = LocalContentColor.current.copy(alpha = 0.8f),
        )
    }
}

@Composable
private fun PlayModeButton(
    mode: PlayMode,
    icon: ImageVector,
    label: String,
    playerPackage: String?,
    scale: Float,
    onClick: () -> Unit,
) {
    val state = (mode as? PlayMode.Standard)?.state
    val stateLabel = when (state) {
        null -> null
        PlayMode.State.Off -> stringResource(R.string.music_widget_mode_off)
        PlayMode.State.On -> stringResource(R.string.music_widget_mode_on)
        PlayMode.State.One -> stringResource(R.string.music_widget_repeat_one)
    }
    val customIcon = (mode as? PlayMode.Custom)?.let { rememberPlayerIcon(it, playerPackage) }
    val color = LocalContentColor.current
    Box(
        modifier = Modifier
            .size(38.dp * scale, 44.dp * scale.coerceAtLeast(1f))
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                if (stateLabel != null) stateDescription = stateLabel
            }
            .drawBehind {
                if (state == PlayMode.State.On || state == PlayMode.State.One) {
                    drawCircle(
                        color = color,
                        radius = 2.dp.toPx(),
                        center = Offset(size.width / 2f, size.height - 5.dp.toPx()),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = customIcon ?: rememberVectorPainter(icon),
            contentDescription = null,
            modifier = Modifier.size((if (customIcon != null) 27.dp else 24.dp) * scale),
            tint = if (state == PlayMode.State.Off) color.copy(alpha = 0.6f) else color,
        )
    }
}

/**
 * Icon that the player provides for [mode]. It shows whether the mode is on.
 * Players leave different amounts of empty space around their icons, which is removed.
 */
@Composable
private fun rememberPlayerIcon(mode: PlayMode.Custom, playerPackage: String?): Painter? {
    val context = LocalContext.current
    val size = with(LocalDensity.current) { 96.dp.roundToPx() }
    return remember(mode.action.icon, playerPackage, size) {
        if (playerPackage == null) return@remember null
        try {
            val resources = context.packageManager.getResourcesForApplication(playerPackage)
            ResourcesCompat.getDrawable(resources, mode.action.icon, null)
                ?.toBitmap(size, size, Bitmap.Config.ARGB_8888)
                ?.let { trimIcon(it) }
                ?.let { BitmapPainter(it.asImageBitmap()) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Resources.NotFoundException) {
            null
        }
    }
}

/** Cuts [icon] to the smallest centered square. Null if it is empty. */
internal fun trimIcon(icon: Bitmap): Bitmap? {
    val pixels = IntArray(icon.width * icon.height)
    icon.getPixels(pixels, 0, icon.width, 0, 0, icon.width, icon.height)
    var left = icon.width
    var top = icon.height
    var right = -1
    var bottom = -1
    for (i in pixels.indices) {
        if (pixels[i] ushr 24 < 24) continue
        left = minOf(left, i % icon.width)
        right = maxOf(right, i % icon.width)
        top = minOf(top, i / icon.width)
        bottom = maxOf(bottom, i / icon.width)
    }
    if (right < 0) return null
    val width = right - left + 1
    val height = bottom - top + 1
    val size = maxOf(width, height)
    return createBitmap(size, size).applyCanvas {
        drawBitmap(icon, (size - width) / 2f - left, (size - height) / 2f - top, null)
    }
}

@Composable
private fun Modifier.glassSurface(): Modifier {
    val color = LocalContentColor.current
    return clip(CircleShape)
        .background(color.copy(alpha = 0.16f))
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(color.copy(alpha = 0.7f), color.copy(alpha = 0.2f))
            ),
            shape = CircleShape,
        )
}

@Composable
private fun GlassButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .glassSurface()
            .clickable(onClickLabel = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.48f))
    }
}

internal fun smallIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(pathData),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

private const val RepeatPath =
    "M17 2.5L20 5.5L17 8.5M4 11V9.500A4 4 0 0 1 8 5.500H20M7 21.500L4 18.500L7 15.500M20 13V14.500A4 4 0 0 1 16 18.500H4"
private val RepeatIcon = smallIcon("Repeat", RepeatPath)
private val RepeatOneIcon = smallIcon("RepeatOne", RepeatPath + "M11 10.500L12.500 9.500V14.500")
private val ShuffleIcon = smallIcon(
    "Shuffle",
    "M17 3.500L20 6.500L17 9.500M17 14.500L20 17.500L17 20.500M3 6.500H6L14 17.500H20M3 17.500H6L8 14.750M12 9.250L14 6.500H20"
)
private val HeadphonesIcon = smallIcon(
    "Headphones",
    "M4 15V12A8 8 0 0 1 20 12V15M4 14H7V20H5.500A1.500 1.500 0 0 1 4 18.500ZM20 14H17V20H18.500A1.500 1.500 0 0 0 20 18.500Z"
)
private val SpeakerIcon = smallIcon(
    "Speaker",
    "M8 3H16A2 2 0 0 1 18 5V19A2 2 0 0 1 16 21H8A2 2 0 0 1 6 19V5A2 2 0 0 1 8 3ZM12 7V7.010M12 11.500A3 3 0 0 1 12 17.500A3 3 0 0 1 12 11.500"
)
private val PhoneIcon = smallIcon(
    "Phone",
    "M9 3H15A2 2 0 0 1 17 5V19A2 2 0 0 1 15 21H9A2 2 0 0 1 7 19V5A2 2 0 0 1 9 3ZM11 18H13"
)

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

internal val PreviousIcon = playerIcon("Previous", "M16 7.5V24.5L3 16ZM29 7.5V24.5L16 16Z")
internal val NextIcon = playerIcon("Next", "M16 7.5V24.5L29 16ZM3 7.5V24.5L16 16Z")
internal val PlayIcon = playerIcon("Play", "M9 5V27L27 16Z")
internal val PauseIcon = playerIcon("Pause", "M7.5 5H12.5V27H7.5ZM19.500 5H24.500V27H19.500Z")
