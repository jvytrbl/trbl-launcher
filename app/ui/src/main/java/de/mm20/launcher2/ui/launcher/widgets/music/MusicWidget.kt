package de.mm20.launcher2.ui.launcher.widgets.music

import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.music.PlaybackState
import de.mm20.launcher2.music.SupportedActions
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.MissingPermissionBanner
import de.mm20.launcher2.ui.launcher.player.PlayerActivity
import de.mm20.launcher2.ui.launcher.transitions.EnterHomeTransitionParams
import de.mm20.launcher2.ui.launcher.transitions.HandleEnterHomeTransition
import de.mm20.launcher2.ui.locals.LocalWindowSize
import de.mm20.launcher2.widgets.MusicWidget

@Composable
fun MusicWidget(widget: MusicWidget) {
    val viewModel: MusicWidgetVM = viewModel(key = "music-widget-${widget.id}")

    val albumArt by viewModel.albumArt.collectAsStateWithLifecycle(null)
    val title by viewModel.title.collectAsStateWithLifecycle(null)
    val artist by viewModel.artist.collectAsStateWithLifecycle(null)
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle(PlaybackState.Stopped)
    val position by viewModel.position.collectAsStateWithLifecycle(null)
    val duration by viewModel.duration.collectAsStateWithLifecycle(null)
    val supportedActions by viewModel.supportedActions.collectAsStateWithLifecycle(SupportedActions())
    val shuffleMode by viewModel.shuffleMode.collectAsStateWithLifecycle(null)
    val repeatMode by viewModel.repeatMode.collectAsStateWithLifecycle(null)
    val playbackDevice by viewModel.playbackDevice.collectAsStateWithLifecycle(null)
    val hasPermission by viewModel.hasPermission.collectAsStateWithLifecycle(true)

    val context = LocalContext.current
    val hasMedia = title != null || artist != null

    Column(modifier = Modifier.fillMaxWidth()) {
        AnimatedVisibility(!hasPermission) {
            MissingPermissionBanner(
                modifier = Modifier.padding(16.dp),
                text = stringResource(R.string.missing_permission_music_widget),
                onClick = {
                    viewModel.requestPermission(context as AppCompatActivity)
                }
            )
        }

        var coverBounds by remember { mutableStateOf(IntRect.Zero) }
        MusicCard(
            title = if (hasMedia) title.orEmpty() else stringResource(R.string.music_widget_no_data),
            artist = artist.orEmpty(),
            albumArt = albumArt.takeIf { hasMedia },
            isPlaying = playbackState == PlaybackState.Playing,
            position = position.takeIf { hasMedia },
            duration = duration.takeIf { hasMedia },
            onSeek = if (
                playbackState != PlaybackState.Stopped &&
                supportedActions.seekTo &&
                widget.config.interactiveProgressBar
            ) viewModel::seekTo else null,
            onPrevious = if (supportedActions.skipToPrevious) viewModel::skipPrevious else null,
            onTogglePause = viewModel::togglePause,
            onNext = if (supportedActions.skipToNext) viewModel::skipNext else null,
            shuffleMode = shuffleMode,
            onToggleShuffle = viewModel::toggleShuffle,
            repeatMode = repeatMode,
            onCycleRepeat = viewModel::cycleRepeat,
            playbackDevice = playbackDevice,
            onDeviceClick = { viewModel.openOutputSwitcher(context as AppCompatActivity) },
            playerPackage = viewModel.currentPlayerPackage,
            onClick = if (hasMedia) {
                { PlayerActivity.open(context) }
            } else null,
            onCoverClick = {
                if (hasMedia) PlayerActivity.open(context) else viewModel.openPlayer(context)
            },
            onCoverLongClick = { viewModel.openPlayerSelector(context) },
            coverModifier = Modifier.onGloballyPositioned {
                coverBounds = it.boundsInWindow().roundToIntRect()
            },
        )

        val art = albumArt
        if (hasMedia && art != null) {
            val windowSize = LocalWindowSize.current
            HandleEnterHomeTransition {
                if (
                    it.componentName.packageName == viewModel.currentPlayerPackage &&
                    coverBounds.right > 0f && coverBounds.left < windowSize.width &&
                    coverBounds.bottom > 0f && coverBounds.top < windowSize.height
                ) {
                    return@HandleEnterHomeTransition EnterHomeTransitionParams(coverBounds) { _, _ ->
                        MusicCover(art)
                    }
                }
                return@HandleEnterHomeTransition null
            }
        }
    }
}
