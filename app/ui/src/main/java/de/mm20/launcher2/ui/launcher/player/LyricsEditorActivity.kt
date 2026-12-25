package de.mm20.launcher2.ui.launcher.player

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.music.OwnLyrics
import de.mm20.launcher2.music.PlaybackClock
import de.mm20.launcher2.music.PlaybackState
import de.mm20.launcher2.music.SupportedActions
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.launcher.widgets.music.MusicWidgetVM
import de.mm20.launcher2.ui.theme.LauncherTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** To add lyrics to the song that plays, and to tap along until they fit to it */
class LyricsEditorActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val transparent = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(transparent, transparent)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { LauncherTheme { LyricsEditorPage(onClose = { finish() }) } }
    }

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, LyricsEditorActivity::class.java))
    }
}

@Composable
private fun LyricsEditorPage(onClose: () -> Unit) {
    val viewModel: LyricsEditorVM = viewModel()
    val controls: MusicWidgetVM = viewModel()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = viewModel.state
    val song = viewModel.song
    val playing by viewModel.playing.collectAsStateWithLifecycle()
    val albumArt by controls.albumArt.collectAsStateWithLifecycle(null)
    val playbackState by controls.playbackState.collectAsStateWithLifecycle(PlaybackState.Stopped)
    val supported by controls.supportedActions.collectAsStateWithLifecycle(SupportedActions())
    val style by remember(context) { LyricsStyleStore.get(context) }.style.collectAsStateWithLifecycle()

    var clock by remember { mutableStateOf<PlaybackClock?>(null) }
    val reported by viewModel.clock.collectAsStateWithLifecycle(null)
    LaunchedEffect(reported) { clock = reported }
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(clock) {
        val current = clock ?: return@LaunchedEffect
        position = current.currentPosition()
        while (current.speed != 0f) {
            followFrame()
            position = current.currentPosition()
        }
    }

    fun playFrom(to: Long) {
        if (supported.seekTo) {
            controls.seekTo(to)
            // Until the player reports it
            clock = clock?.copy(position = to, updateTime = SystemClock.elapsedRealtime())
        } else if (to == 0L && position > 4000L) {
            // Some players only offer this. After a few seconds, it goes to the song's beginning.
            controls.skipPrevious()
        }
        if (playbackState != PlaybackState.Playing) controls.togglePause()
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) { readText(context, uri) }
            if (read.isNullOrBlank()) viewModel.hasFailed = true
            else { viewModel.hasFailed = false; state.text = read }
        }
    }

    BackHandler(state.step != LyricsEditorState.Step.Text) { state.step = LyricsEditorState.Step.Text }

    CompositionLocalProvider(LocalLyricsStyle provides style) {
        LyricsEditorContent(
            state = state,
            title = song?.title.orEmpty(),
            artist = song?.artist.orEmpty(),
            albumArt = albumArt,
            hasSong = song != null,
            isOtherSong = song != null && playing.let { it == null || it.title != song.title || it.artist != song.artist },
            hasOwn = viewModel.hasOwn,
            hasFailed = viewModel.hasFailed,
            isPlaying = playbackState == PlaybackState.Playing,
            position = { position },
            exactPosition = { clock?.currentPosition() ?: position },
            onClose = onClose,
            onPaste = {
                val pasted = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                    ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                if (pasted.isNotBlank()) state.text = if (state.text.isBlank()) pasted else state.text.trimEnd() + "\n" + pasted
            },
            onFile = { pickFile.launch(arrayOf("*/*")) },
            onRemove = { viewModel.save(null, then = onClose) },
            onNext = { if (state.useText()) viewModel.save() },
            onSavePlain = { if (state.useText()) viewModel.save(then = onClose) },
            onPlayFrom = ::playFrom,
            onTogglePause = controls::togglePause,
            onAllTapped = { viewModel.save() },
            onDone = { viewModel.save(then = onClose) },
        )
    }
}

private fun readText(context: Context, uri: Uri): String? = try {
    context.contentResolver.openInputStream(uri)?.use { stream ->
        val bytes = ByteArray(OwnLyrics.MaxLength * 2)
        var size = 0
        while (size < bytes.size) {
            val read = stream.read(bytes, size, bytes.size - size)
            if (read < 0) break
            size += read
        }
        // Pictures, songs and the like
        String(bytes, 0, size).takeIf { '\u0000' !in it }
    }
} catch (_: Exception) {
    null
}

@Composable
internal fun LyricsEditorContent(
    state: LyricsEditorState,
    title: String,
    artist: String,
    albumArt: Bitmap?,
    hasSong: Boolean = true,
    isOtherSong: Boolean = false,
    hasOwn: Boolean = false,
    hasFailed: Boolean = false,
    isPlaying: Boolean = true,
    position: () -> Long = { 0L },
    /** Not the one of the last frame, which can be a little old */
    exactPosition: () -> Long = position,
    onClose: () -> Unit = {},
    onPaste: () -> Unit = {},
    onFile: () -> Unit = {},
    onRemove: () -> Unit = {},
    onNext: () -> Unit = {},
    onSavePlain: () -> Unit = {},
    onPlayFrom: (Long) -> Unit = {},
    onTogglePause: () -> Unit = {},
    onAllTapped: () -> Unit = {},
    onDone: () -> Unit = {},
) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color(0xFF17171B))) {
            AmbientBackground(albumArt, isMoving = false)
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            title.ifBlank { stringResource(R.string.lyrics_own_title) },
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (artist.isNotBlank()) Text(
                            artist, style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassButton(null, onClose, icon = R.drawable.close_24px, description = stringResource(R.string.player_close))
                }
                if (hasFailed) Note(stringResource(R.string.lyrics_own_failed))
                if (!hasSong) Note(stringResource(R.string.lyrics_own_nothing_plays))
                else if (isOtherSong && state.step != LyricsEditorState.Step.Text) Note(stringResource(R.string.lyrics_own_other_song, title))
                when (state.step) {
                    LyricsEditorState.Step.Text -> TextStep(state, hasSong, hasOwn, onPaste, onFile, onRemove, onNext, onSavePlain)
                    LyricsEditorState.Step.Tap -> TapStep(state, isOtherSong, isPlaying, exactPosition, onPlayFrom, onTogglePause, onAllTapped)
                    LyricsEditorState.Step.Check -> CheckStep(state, isOtherSong, isPlaying, position, onPlayFrom, onTogglePause, onDone)
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun ColumnScope.TextStep(
    state: LyricsEditorState, hasSong: Boolean, hasOwn: Boolean,
    onPaste: () -> Unit, onFile: () -> Unit, onRemove: () -> Unit, onNext: () -> Unit, onSavePlain: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassButton(stringResource(R.string.lyrics_own_paste), onPaste)
        GlassButton(stringResource(R.string.lyrics_own_file), onFile)
        if (hasOwn) GlassButton(stringResource(R.string.lyrics_own_remove), onRemove)
    }
    Box(Modifier.weight(1f).fillMaxWidth().glassPanel(RoundedCornerShape(28.dp)).padding(horizontal = 20.dp)) {
        if (state.text.isEmpty()) Text(
            stringResource(R.string.lyrics_own_hint), style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 20.dp),
        )
        BasicTextField(
            value = state.text,
            onValueChange = { state.text = it.take(OwnLyrics.MaxLength) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White, fontSize = 18.sp, lineHeight = 28.sp),
            cursorBrush = SolidColor(Color.White),
            modifier = Modifier.fillMaxSize().padding(vertical = 20.dp),
        )
    }
    val ready = hasSong && state.text.isNotBlank()
    GlassButton(stringResource(R.string.lyrics_own_continue), onNext, Modifier.fillMaxWidth(), isMain = true, enabled = ready)
    GlassButton(stringResource(R.string.lyrics_own_save_plain), onSavePlain, Modifier.fillMaxWidth(), enabled = ready)
}

@Composable
private fun ColumnScope.TapStep(
    state: LyricsEditorState, isOtherSong: Boolean, isPlaying: Boolean, position: () -> Long,
    onPlayFrom: (Long) -> Unit, onTogglePause: () -> Unit, onAllTapped: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.lyrics_own_tap)
    val canTap = state.isTapping && !isOtherSong
    val currentPosition by rememberUpdatedState(position)
    val currentOnAllTapped by rememberUpdatedState(onAllTapped)
    fun tap() {
        val isLast = state.tap(currentPosition())
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (isLast) currentOnAllTapped()
    }
    Box(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .then(
                // In the moment the finger touches, not when it is lifted
                if (canTap) Modifier
                    .semantics { onClick(label) { tap(); true } }
                    .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); tap() } }
                else Modifier
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (!state.isTapping) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Text(stringResource(R.string.lyrics_own_start_hint), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                GlassButton(stringResource(R.string.lyrics_own_start), { onPlayFrom(state.startTapping()) }, isMain = true, enabled = !isOtherSong)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                for (i in state.next - 1..state.next + 2) {
                    val line = state.lines.getOrNull(i)?.text ?: continue
                    val isNext = i == state.next
                    Text(
                        line,
                        fontSize = if (isNext) 34.sp else 20.sp, lineHeight = if (isNext) 41.sp else 26.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        maxLines = if (isNext) 5 else 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alpha(if (isNext) 1f else if (i < state.next) 0.35f else 0.55f - 0.15f * (i - state.next - 1)),
                    )
                    if (isNext) Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
                }
            }
            Text(
                "${state.next + 1} / ${state.lines.size}", style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayButton(isPlaying, onTogglePause)
        GlassButton(
            stringResource(R.string.lyrics_own_undo), { onPlayFrom(state.undo()) },
            Modifier.weight(1f), enabled = state.isTapping && state.next > 0 && !isOtherSong,
        )
        GlassButton(stringResource(R.string.lyrics_own_edit), { state.step = LyricsEditorState.Step.Text }, Modifier.weight(1f))
    }
}

@Composable
private fun ColumnScope.CheckStep(
    state: LyricsEditorState, isOtherSong: Boolean, isPlaying: Boolean, position: () -> Long,
    onPlayFrom: (Long) -> Unit, onTogglePause: () -> Unit, onDone: () -> Unit,
) {
    val lyrics = remember(state.lines, state.shift) { OwnLyrics.parse(state.result()) }
    Text(stringResource(R.string.lyrics_own_check), style = MaterialTheme.typography.titleMedium)
    Box(Modifier.weight(1f).fillMaxWidth().glassPanel(RoundedCornerShape(28.dp))) {
        if (lyrics != null) LyricsList(
            lyrics = lyrics, position = position, fontSize = 28.sp, focus = 0.42f, horizontalPadding = 20.dp, spacing = 14.dp,
            onLineClick = { if (!isOtherSong) onPlayFrom(it.start) },
            centered = true,
            modifier = Modifier.fillMaxSize().fadeEdges(40.dp, 40.dp),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassButton(stringResource(R.string.lyrics_own_earlier), { state.shiftBy(-100) }, Modifier.weight(1f))
        Text("%+.1f s".format(state.shift / 1000f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(0.6f))
        GlassButton(stringResource(R.string.lyrics_own_later), { state.shiftBy(100) }, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayButton(isPlaying, onTogglePause)
        GlassButton(
            stringResource(R.string.lyrics_own_redo),
            { val now = position() - state.shift; onPlayFrom(state.startTapping(state.lines.indexOfLast { (it.start ?: 0L) <= now }.coerceAtLeast(0))) },
            Modifier.weight(1f), enabled = !isOtherSong,
        )
        GlassButton(stringResource(R.string.lyrics_own_edit), { state.step = LyricsEditorState.Step.Text }, Modifier.weight(0.7f))
    }
    GlassButton(stringResource(R.string.lyrics_own_done), onDone, Modifier.fillMaxWidth(), isMain = true)
}

@Composable
private fun PlayButton(isPlaying: Boolean, onClick: () -> Unit) = GlassButton(
    null, onClick, icon = if (isPlaying) R.drawable.pause_24px_filled else R.drawable.play_arrow_24px,
    description = stringResource(if (isPlaying) R.string.home_music_pause else R.string.home_music_play),
)

/** A pill of smoky glass, or a white one for what comes next */
@Composable
internal fun GlassButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isMain: Boolean = false,
    enabled: Boolean = true,
    icon: Int? = null,
    description: String? = null,
) {
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .heightIn(min = 48.dp)
            .then(if (text == null) Modifier.size(48.dp) else Modifier)
            .clip(CircleShape)
            .background(if (isMain) Color.White else Color(0x40101014))
            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            .clickable(enabled = enabled, onClickLabel = description, role = Role.Button, onClick = onClick)
            .then(if (text == null) Modifier else Modifier.padding(horizontal = 18.dp, vertical = 12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = description, tint = Color.White)
        if (text != null) Text(
            text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            color = if (isMain) Color(0xFF17171B) else Color.White, maxLines = 2,
        )
    }
}
