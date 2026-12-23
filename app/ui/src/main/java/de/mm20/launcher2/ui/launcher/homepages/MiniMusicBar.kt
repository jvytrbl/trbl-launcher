package de.mm20.launcher2.ui.launcher.homepages

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.music.MusicService
import de.mm20.launcher2.music.PlaybackState
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.launcher.player.PlayerActivity
import org.koin.compose.koinInject
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** Height of the mini music bar, with its gap to the page dots */
internal val MiniBarSpace = 64.dp

/** Whether something is playing or paused, so that the bar is worth showing */
@Composable
internal fun rememberHasMusic(): Boolean {
    val musicService: MusicService = koinInject()
    val title by musicService.title.collectAsStateWithLifecycle(initialValue = null)
    val state by musicService.playbackState.collectAsStateWithLifecycle(initialValue = PlaybackState.Stopped)
    val playing = title != null && state != PlaybackState.Stopped
    // Between two songs players report no song for a moment: only gone when gone for a while
    var shown by remember { mutableStateOf(playing) }
    LaunchedEffect(playing) {
        if (playing) shown = true
        else {
            delay(4000)
            shown = false
        }
    }
    return shown
}

/**
 * A slim glass bar on the app pages: the cover, the song and play/pause and next.
 * A tap opens the music player.
 */
@Composable
internal fun MiniMusicBar(
    modifier: Modifier = Modifier,
    /** False on the lyrics page, whose background is not the wallpaper: a plain see-through bar then */
    onWallpaper: Boolean = true,
) {
    val musicService: MusicService = koinInject()
    val context = LocalContext.current
    val title by musicService.title.collectAsStateWithLifecycle(initialValue = null)
    val artist by musicService.artist.collectAsStateWithLifecycle(initialValue = null)
    val art by musicService.albumArt.collectAsStateWithLifecycle(initialValue = null)
    val state by musicService.playbackState.collectAsStateWithLifecycle(initialValue = PlaybackState.Stopped)
    val cover = remember(art) { art?.asImageBitmap() }
    val shape = RoundedCornerShape(22.dp)

    Row(
        modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .then(if (onWallpaper) glassModifier(shape) else Modifier.background(Color.White.copy(alpha = 0.12f)))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
            .clickable { PlayerActivity.open(context) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            if (cover != null) {
                Image(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(38.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                title ?: "",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!artist.isNullOrBlank()) {
                Text(
                    artist!!,
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val playing = state == PlaybackState.Playing
        BarButton(
            icon = if (playing) R.drawable.pause_24px_filled else R.drawable.play_arrow_24px,
            label = stringResource(if (playing) R.string.home_music_pause else R.string.home_music_play),
        ) { musicService.togglePause() }
        BarButton(
            icon = R.drawable.skip_next_24px,
            label = stringResource(R.string.home_music_next),
        ) { musicService.next() }
    }
}

@Composable
private fun BarButton(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
