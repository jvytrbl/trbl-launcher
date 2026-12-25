package de.mm20.launcher2.ui.launcher.player

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.music.PlayMode
import de.mm20.launcher2.music.PlaybackClock
import de.mm20.launcher2.music.PlaybackDevice
import de.mm20.launcher2.music.PlaybackState
import de.mm20.launcher2.music.SupportedActions
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.launcher.widgets.music.DeviceIcon
import de.mm20.launcher2.ui.launcher.widgets.music.MusicWidgetVM
import de.mm20.launcher2.ui.launcher.widgets.music.NextIcon
import de.mm20.launcher2.ui.launcher.widgets.music.PauseIcon
import de.mm20.launcher2.ui.launcher.widgets.music.PlayIcon
import de.mm20.launcher2.ui.launcher.widgets.music.PlaybackControls
import de.mm20.launcher2.ui.launcher.widgets.music.PreviousIcon
import de.mm20.launcher2.ui.launcher.widgets.music.Progress
import de.mm20.launcher2.ui.launcher.widgets.music.smallIcon
import kotlinx.coroutines.delay

internal enum class PlayerMode {
    /** Large cover, with a lyrics card below */
    Cover,

    /** Large lyrics with all controls */
    Lyrics,

    /** The controls have shrunk to a slim bar */
    Immersive,
}

private const val HideControlsAfter = 4000L

internal data class PlayerInfo(
    val title: String,
    val artist: String,
    val albumArt: Bitmap?,
    val isPlaying: Boolean,
    val duration: Long?,
    val canSeek: Boolean,
    val canSkipPrevious: Boolean,
    val canSkipNext: Boolean,
    val shuffleMode: PlayMode?,
    val repeatMode: PlayMode?,
    val device: PlaybackDevice?,
    val playerPackage: String?,
    val lyrics: LyricsState,
    /** Such as the playlist */
    val source: String? = null,
)

internal class PlayerActions(
    val close: () -> Unit = {},
    val openApp: () -> Unit = {},
    val togglePause: () -> Unit = {},
    val previous: () -> Unit = {},
    val next: () -> Unit = {},
    val seek: (Long) -> Unit = {},
    val toggleShuffle: () -> Unit = {},
    val cycleRepeat: () -> Unit = {},
    val switchOutput: () -> Unit = {},
    val retryLyrics: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val addLyrics: () -> Unit = {},
)

@Composable
internal fun PlayerPage(onClose: () -> Unit) {
    val controls: MusicWidgetVM = viewModel()
    val viewModel: PlayerVM = viewModel()
    val context = LocalContext.current
    val activity = LocalActivity.current

    val title by controls.title.collectAsStateWithLifecycle(null)
    val artist by controls.artist.collectAsStateWithLifecycle(null)
    val albumArt by controls.albumArt.collectAsStateWithLifecycle(null)
    val playbackState by controls.playbackState.collectAsStateWithLifecycle(PlaybackState.Stopped)
    val duration by controls.duration.collectAsStateWithLifecycle(null)
    val actions by controls.supportedActions.collectAsStateWithLifecycle(SupportedActions())
    val shuffleMode by controls.shuffleMode.collectAsStateWithLifecycle(null)
    val repeatMode by controls.repeatMode.collectAsStateWithLifecycle(null)
    val device by controls.playbackDevice.collectAsStateWithLifecycle(null)
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val source by controls.queueTitle.collectAsStateWithLifecycle(null)
    val styleStore = remember(context) { LyricsStyleStore.get(context) }
    val lyricsStyle by styleStore.style.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }

    var clock by remember { mutableStateOf<PlaybackClock?>(null) }
    val reportedClock by viewModel.clock.collectAsStateWithLifecycle(null)
    LaunchedEffect(reportedClock) { clock = reportedClock }

    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(clock) {
        val current = clock ?: return@LaunchedEffect
        position = current.currentPosition()
        while (current.speed != 0f) {
            followFrame()
            position = current.currentPosition()
        }
    }

    val isPlaying = playbackState == PlaybackState.Playing
    val info = PlayerInfo(
        title = title.orEmpty(),
        artist = artist.orEmpty(),
        albumArt = albumArt,
        isPlaying = isPlaying,
        duration = duration,
        canSeek = playbackState != PlaybackState.Stopped && actions.seekTo,
        canSkipPrevious = actions.skipToPrevious,
        canSkipNext = actions.skipToNext,
        shuffleMode = shuffleMode,
        repeatMode = repeatMode,
        device = device,
        playerPackage = controls.currentPlayerPackage,
        lyrics = lyrics,
        source = source,
    )
    val playerActions = remember(controls, viewModel, activity) {
        PlayerActions(
            close = onClose,
            openApp = { controls.openPlayer(context) },
            togglePause = controls::togglePause,
            previous = controls::skipPrevious,
            next = controls::skipNext,
            seek = {
                controls.seekTo(it)
                // Shown until the player reports the new position
                clock = clock?.copy(
                    position = it, updateTime = android.os.SystemClock.elapsedRealtime()
                )
            },
            toggleShuffle = controls::toggleShuffle,
            cycleRepeat = controls::cycleRepeat,
            switchOutput = { (activity as? AppCompatActivity)?.let(controls::openOutputSwitcher) },
            retryLyrics = viewModel::retryLyrics,
            openSettings = { showSettings = true },
            addLyrics = { LyricsEditorActivity.open(context) },
        )
    }

    var mode by rememberSaveable { mutableStateOf(PlayerMode.Cover) }
    CompositionLocalProvider(LocalLyricsStyle provides lyricsStyle) {
        PlayerContent(
            info = info,
            actions = playerActions,
            // The controls stay while the settings are open
            mode = if (showSettings && mode == PlayerMode.Immersive) PlayerMode.Lyrics else mode,
            onModeChange = { mode = it },
            position = { position },
        )
    }
    if (showSettings) {
        LyricsSettingsSheet(
            style = lyricsStyle,
            onChange = { style -> styleStore.update { style } },
            onDismiss = { showSettings = false },
            onOwnLyrics = {
                showSettings = false
                LyricsEditorActivity.open(context)
            },
        )
    }

    val keepScreenOn = isPlaying && mode != PlayerMode.Cover
    DisposableEffect(activity, keepScreenOn) {
        if (keepScreenOn) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

@Composable
internal fun PlayerContent(
    info: PlayerInfo,
    actions: PlayerActions,
    mode: PlayerMode,
    onModeChange: (PlayerMode) -> Unit,
    position: () -> Long,
) {
    BackHandler(mode != PlayerMode.Cover) { onModeChange(PlayerMode.Cover) }

    var interactions by remember { mutableIntStateOf(0) }
    val accessibilityManager = LocalAccessibilityManager.current
    val hasLyrics = info.lyrics is LyricsState.Found
    LaunchedEffect(mode, interactions, hasLyrics) {
        if (mode == PlayerMode.Immersive && !hasLyrics) onModeChange(PlayerMode.Lyrics)
        if (mode != PlayerMode.Lyrics || !hasLyrics) return@LaunchedEffect
        // Longer for people who use accessibility services
        delay(
            accessibilityManager?.calculateRecommendedTimeoutMillis(
                HideControlsAfter, containsIcons = true, containsControls = true
            ) ?: HideControlsAfter
        )
        onModeChange(PlayerMode.Immersive)
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF17171B))
        ) {
            AmbientBackground(
                info.albumArt,
                isMoving = info.isPlaying,
                motion = LocalLyricsStyle.current.motion,
            )
            AnimatedContent(
                targetState = mode == PlayerMode.Cover,
                transitionSpec = {
                    (fadeIn(tween(350)) + scaleIn(tween(350), 0.96f)) togetherWith
                            (fadeOut(tween(250)) + scaleOut(tween(250), 0.96f))
                },
                label = "page",
            ) { showCover ->
                if (showCover) {
                    CoverPage(info, actions, position, onShowLyrics = { onModeChange(PlayerMode.Lyrics) })
                } else {
                    LyricsPage(
                        info = info,
                        actions = actions,
                        position = position,
                        showControls = mode != PlayerMode.Immersive,
                        onShowControls = { onModeChange(PlayerMode.Lyrics) },
                        onHideLyrics = { onModeChange(PlayerMode.Cover) },
                        onInteraction = { interactions++ },
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverPage(
    info: PlayerInfo,
    actions: PlayerActions,
    position: () -> Long,
    onShowLyrics: () -> Unit,
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onSwipeDown(actions.close)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val coverSize = minOf(maxWidth - 48.dp, maxHeight * 0.44f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopBar(info, actions, onClose = actions.close, stringResource(R.string.player_close))
            Cover(
                albumArt = info.albumArt,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(coverSize)
                    .shadow(24.dp, RoundedCornerShape(28.dp)),
                onClick = actions.openApp,
                clickLabel = stringResource(R.string.player_open_app),
            )
            Column(
                Modifier
                    .padding(horizontal = 24.dp)
                    .padding(top = 18.dp)
            ) {
                TitleAndArtist(info, titleSize = 24, artistSize = 17)
                ProgressWithTime(info, actions, position, Modifier.padding(top = 10.dp))
                Controls(info, actions, Modifier.padding(top = 8.dp))
            }
            LyricsCard(
                info = info,
                position = position,
                onShowLyrics = onShowLyrics,
                onRetry = actions.retryLyrics,
                onAddLyrics = actions.addLyrics,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(top = 18.dp)
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

@Composable
private fun LyricsCard(
    info: PlayerInfo,
    position: () -> Long,
    onShowLyrics: () -> Unit,
    onRetry: () -> Unit,
    onAddLyrics: () -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    val showLyrics = stringResource(R.string.player_show_lyrics)
    Box(
        modifier = modifier
            .glassPanel(shape)
            .then(
                when (info.lyrics) {
                    is LyricsState.Found -> Modifier.clickable(
                        onClickLabel = showLyrics, role = Role.Button, onClick = onShowLyrics
                    )

                    LyricsState.Error -> Modifier.clickable(role = Role.Button, onClick = onRetry)
                    else -> Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (info.lyrics is LyricsState.Found) {
            LyricsList(
                lyrics = info.lyrics.lyrics,
                position = position,
                fontSize = 20.sp,
                focus = 0.3f,
                horizontalPadding = 20.dp,
                spacing = 12.dp,
                userScrollEnabled = false,
                modifier = Modifier
                    .fillMaxSize()
                    .fadeEdges(28.dp, 36.dp),
            )
        } else {
            LyricsMessage(info.lyrics, onAddLyrics)
        }
    }
}

@Composable
internal fun LyricsMessage(state: LyricsState, onAddLyrics: (() -> Unit)? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
        text = stringResource(
            when (state) {
                LyricsState.Loading -> R.string.player_lyrics_loading
                LyricsState.Error -> R.string.player_lyrics_error
                else -> R.string.player_lyrics_not_found
            }
        ),
        modifier = Modifier.padding(24.dp),
        style = MaterialTheme.typography.titleMedium,
        color = Color.White.copy(alpha = 0.8f),
        textAlign = TextAlign.Center,
    )
    if (state == LyricsState.NotFound && onAddLyrics != null) {
        GlassButton(stringResource(R.string.lyrics_own_add), onAddLyrics)
    }
    }
}

@Composable
private fun LyricsPage(
    info: PlayerInfo,
    actions: PlayerActions,
    position: () -> Long,
    showControls: Boolean,
    onShowControls: () -> Unit,
    onHideLyrics: () -> Unit,
    onInteraction: () -> Unit,
) {
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(180.dp) }
    var panelHeight by remember { mutableStateOf(200.dp) }
    val fadeTop by animateDpAsState(if (showControls) headerHeight else 56.dp, tween(500), label = "top")
    val fadeBottom by animateDpAsState(panelHeight, tween(500), label = "bottom")

    Box(Modifier.fillMaxSize()) {
        when (val state = info.lyrics) {
            is LyricsState.Found -> LyricsList(
                lyrics = state.lyrics,
                position = position,
                fontSize = 30.sp,
                focus = if (state.lyrics.isSynced) 0.36f else 0.2f,
                horizontalPadding = 24.dp,
                bottomPadding = panelHeight + 48.dp,
                onLineClick = if (info.canSeek) {
                    { actions.seek(it.start) }
                } else null,
                modifier = Modifier
                    .fillMaxSize()
                    .fadeEdges({ fadeTop }, { fadeBottom }, softness = 72.dp),
            )

            else -> Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(20.dp))
                    .then(
                        if (state == LyricsState.Error) Modifier.clickable(
                            role = Role.Button, onClick = actions.retryLyrics
                        ) else Modifier
                    )
            ) { LyricsMessage(state) }
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(400)),
        ) {
            Column(
                Modifier
                    .onSizeChanged { headerHeight = with(density) { it.height.toDp() } }
                    .onAnyTouch(onInteraction)
                    .onSwipeDown(onHideLyrics)
                    .statusBarsPadding()
            ) {
                TopBar(
                    info, actions, onClose = onHideLyrics, stringResource(R.string.player_hide_lyrics)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(
                        albumArt = info.albumArt,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(60.dp),
                        onClick = onHideLyrics,
                        clickLabel = stringResource(R.string.player_hide_lyrics),
                    )
                    Column(Modifier.weight(1f)) {
                        TitleAndArtist(info, titleSize = 19, artistSize = 15)
                    }
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { panelHeight = with(density) { it.height.toDp() } }
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
        ) {
            // Not on the content itself, which is drawn again in every frame
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer()
                    .glassPanel(RoundedCornerShape(28.dp))
            )
            AnimatedContent(
                targetState = showControls,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp)),
                transitionSpec = {
                    (fadeIn(tween(300, delayMillis = 120)) togetherWith fadeOut(tween(160)))
                        .using(SizeTransform { _, _ -> tween(420) })
                },
                contentAlignment = Alignment.BottomCenter,
                label = "controls",
            ) { showAll ->
                if (showAll) {
                    Column(
                        Modifier
                            .onAnyTouch(onInteraction)
                            .onSwipeDown(onHideLyrics)
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        ProgressWithTime(info, actions, position)
                        Controls(info, actions, Modifier.padding(top = 8.dp))
                    }
                } else {
                    SlimBar(info, actions, position, onClick = onShowControls)
                }
            }
        }
    }
}

@Composable
private fun SlimBar(
    info: PlayerInfo,
    actions: PlayerActions,
    position: () -> Long,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(R.string.player_show_controls),
                role = Role.Button,
                onClick = onClick,
            )
            .drawWithContent {
                drawContent()
                val duration = info.duration ?: return@drawWithContent
                val height = 3.dp.toPx()
                drawRect(
                    color = Color.White,
                    topLeft = Offset(0f, size.height - height),
                    size = Size(
                        size.width * (position().toFloat() / duration).coerceIn(0f, 1f), height
                    ),
                )
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(info.albumArt, RoundedCornerShape(16.dp), Modifier.size(52.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            TitleAndArtist(info, titleSize = 16, artistSize = 14)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row {
                if (info.canSkipPrevious) BarButton(
                    PreviousIcon, stringResource(R.string.music_widget_previous_track), actions.previous
                )
                BarButton(
                    if (info.isPlaying) PauseIcon else PlayIcon,
                    stringResource(
                        if (info.isPlaying) R.string.music_widget_pause else R.string.music_widget_play
                    ),
                    actions.togglePause,
                )
                if (info.canSkipNext) BarButton(
                    NextIcon, stringResource(R.string.music_widget_next_track), actions.next
                )
            }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun TopBar(
    info: PlayerInfo,
    actions: PlayerActions,
    onClose: () -> Unit,
    closeLabel: String,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(60.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClose)
                .semantics { contentDescription = closeLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(ChevronDownIcon, contentDescription = null)
        }
        if (info.source != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    // Room for the buttons on both sides
                    .padding(horizontal = 100.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.player_playing_from),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                )
                Text(
                    info.source,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val settingsLabel = stringResource(R.string.player_lyrics_settings)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = actions.openSettings)
                    .semantics { contentDescription = settingsLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(TuneIcon, contentDescription = null, modifier = Modifier.size(22.dp))
            }
            if (info.device != null) {
                Box(Modifier.padding(start = 4.dp, end = 6.dp)) {
                    DeviceIcon(info.device, size = 40.dp, onClick = actions.switchOutput)
                }
            }
        }
    }
}

private val TuneIcon = smallIcon(
    "Tune",
    "M4 7H13M19 7H20M4 17H6M12 17H20M16 4.500A2.500 2.500 0 1 1 16 9.500A2.500 2.500 0 1 1 16 4.500ZM9 14.500A2.500 2.500 0 1 1 9 19.500A2.500 2.500 0 1 1 9 14.500Z",
)

@Composable
private fun TitleAndArtist(info: PlayerInfo, titleSize: Int, artistSize: Int) {
    val marquee =
        // Own layer, so that its movement does not redraw the rest of the page
        if (info.isPlaying) Modifier.graphicsLayer().basicMarquee(iterations = Int.MAX_VALUE) else Modifier
    Text(
        text = info.title,
        modifier = marquee,
        style = MaterialTheme.typography.titleLarge.copy(
            fontSize = titleSize.sp, lineHeight = (titleSize * 1.25f).sp, fontWeight = FontWeight.Bold
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        text = info.artist,
        modifier = marquee,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = artistSize.sp, lineHeight = (artistSize * 1.3f).sp
        ),
        color = Color.White.copy(alpha = 0.8f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ProgressWithTime(
    info: PlayerInfo,
    actions: PlayerActions,
    position: () -> Long,
    modifier: Modifier = Modifier,
) {
    // Once per second is enough here
    val seconds by remember(position) { derivedStateOf { position() / 1000 } }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier) {
            Progress(
                position = seconds * 1000,
                duration = info.duration,
                onSeek = actions.seek.takeIf { info.canSeek },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val duration = info.duration?.div(1000)
                Time(if (duration != null) seconds.coerceAtMost(duration) else seconds)
                if (duration != null) Time(duration)
            }
        }
    }
}

@Composable
private fun Time(seconds: Long) {
    Text(
        text = android.text.format.DateUtils.formatElapsedTime(seconds).removePrefix("0"),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White.copy(alpha = 0.8f),
    )
}

@Composable
private fun Controls(info: PlayerInfo, actions: PlayerActions, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        PlaybackControls(
            isPlaying = info.isPlaying,
            onPrevious = actions.previous.takeIf { info.canSkipPrevious },
            onTogglePause = actions.togglePause,
            onNext = actions.next.takeIf { info.canSkipNext },
            shuffleMode = info.shuffleMode,
            onToggleShuffle = actions.toggleShuffle,
            repeatMode = info.repeatMode,
            onCycleRepeat = actions.cycleRepeat,
            playerPackage = info.playerPackage,
            modifier = modifier.widthIn(max = 480.dp),
        )
    }
}

@Composable
private fun Cover(
    albumArt: Bitmap?,
    shape: Shape,
    modifier: Modifier,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (onClick != null) Modifier
                    .clickable(role = Role.Button, onClick = onClick)
                    .semantics { if (clickLabel != null) contentDescription = clickLabel }
                else Modifier
            ),
    ) {
        Crossfade(albumArt, label = "cover") { art ->
            if (art != null) {
                Image(
                    bitmap = remember(art) { art.asImageBitmap() },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    // Smoother scaling than the default, the cover is shown large
                    filterQuality = FilterQuality.High,
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF3A3A42)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.music_note_48px),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(0.4f),
                    )
                }
            }
        }
    }
}

internal fun Modifier.glassPanel(shape: Shape): Modifier =
    clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.09f))
            ),
            shape,
        )
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.14f))
            ),
            shape = shape,
        )

internal fun Modifier.fadeEdges(top: Dp, bottom: Dp) = fadeEdges({ 0.dp }, { 0.dp }, top, bottom)

private fun Modifier.fadeEdges(top: () -> Dp, bottom: () -> Dp, softness: Dp) =
    fadeEdges(top, bottom, softness, softness)

/** Hides the content behind [top] and [bottom], with a soft transition. */
private fun Modifier.fadeEdges(
    top: () -> Dp,
    bottom: () -> Dp,
    topSoftness: Dp,
    bottomSoftness: Dp,
): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val start = top().toPx()
        val end = size.height - bottom().toPx()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                (start / size.height).coerceIn(0f, 1f) to Color.Transparent,
                ((start + topSoftness.toPx()) / size.height).coerceIn(0f, 1f) to Color.Black,
                ((end - bottomSoftness.toPx()) / size.height).coerceIn(0f, 1f) to Color.Black,
                (end / size.height).coerceIn(0f, 1f) to Color.Transparent,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

private fun Modifier.onSwipeDown(action: () -> Unit): Modifier = pointerInput(action) {
    var distance = 0f
    detectVerticalDragGestures(
        onDragStart = { distance = 0f },
        onDragEnd = { if (distance > 72.dp.toPx()) action() },
    ) { change, amount ->
        change.consume()
        distance += amount
    }
}

private fun Modifier.onAnyTouch(action: () -> Unit): Modifier = pointerInput(action) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            action()
        }
    }
}

private val ChevronDownIcon = smallIcon("ChevronDown", "M5 9L12 16L19 9")
