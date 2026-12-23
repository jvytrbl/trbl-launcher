package de.mm20.launcher2.ui.launcher.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.music.PlaybackClock
import de.mm20.launcher2.music.PlaybackState
import de.mm20.launcher2.ui.launcher.widgets.music.MusicWidgetVM

/**
 * The lyrics page left of page 1, there while music plays or is paused: the song's lyrics on
 * its flowing cover colours. [bottomBar] goes at the bottom, above [bottomPadding].
 * @param active false while the page is off screen, so that nothing moves or redraws then
 */
@Composable
internal fun LyricsHomePage(
    active: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    bottomBar: @Composable () -> Unit,
) {
    val controls: MusicWidgetVM = viewModel()
    val viewModel: PlayerVM = viewModel()
    val context = LocalContext.current
    val albumArt by controls.albumArt.collectAsStateWithLifecycle(null)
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
            withFrameNanos { position = current.currentPosition() }
        }
    }

    CompositionLocalProvider(LocalContentColor provides Color.White, LocalLyricsStyle provides style) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF17171B))
        ) {
            AmbientBackground(albumArt, isMoving = active && playbackState == PlaybackState.Playing, motion = style.motion)
            when (val state = lyrics) {
                is LyricsState.Found -> LyricsList(
                    lyrics = state.lyrics,
                    position = { position },
                    fontSize = 30.sp,
                    focus = if (state.lyrics.isSynced) 0.36f else 0.2f,
                    horizontalPadding = 24.dp,
                    bottomPadding = bottomPadding + 96.dp,
                    onLineClick = { controls.seekTo(it.start) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topPadding)
                        .fadeEdges(top = 48.dp, bottom = 0.dp)
                        .padding(bottom = bottomPadding),
                )

                else -> Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .then(
                            if (state == LyricsState.Error) Modifier.clickable(
                                role = Role.Button, onClick = viewModel::retryLyrics
                            ) else Modifier
                        )
                ) { LyricsMessage(state) }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPadding)
            ) { bottomBar() }
        }
    }
}
