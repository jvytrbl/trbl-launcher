package com.jvytrbl.lyrics.music

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext

enum class PlaybackState { Paused, Playing, Stopped }

/** The song that a player is showing, in words only: the cover is not part of it */
data class Song(
    val title: String,
    val artist: String,
    val album: String?,
    val duration: Long?,
    val source: String?,
    val coverKey: String,
    val player: String,
)

/**
 * What is playing. One for the whole app, and small: it listens to one player, and holds words and
 * numbers, never a picture.
 */
@SuppressLint("StaticFieldLeak") // The application itself
object Music {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())

    private val controller = MutableStateFlow<MediaController?>(null)
    private val _song = MutableStateFlow<Song?>(null)
    private val state = MutableStateFlow<android.media.session.PlaybackState?>(null)

    val song: StateFlow<Song?> = _song

    fun start(context: Context) {
        app = context.applicationContext
        // For as long as the app lives, as it is the app
        app.getSystemService(AudioManager::class.java).registerAudioPlaybackCallback(soundsChanged, main)
        note("started")
    }

    /** Whether Android lets this app see what is playing */
    fun isAllowed(context: Context): Boolean =
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { it == MusicListener.component(context).flattenToString() || it == MusicListener.component(context).flattenToShortString() }

    // ---- which player

    private var isConnected = false
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { choose(it.orEmpty(), "changed") }

    /**
     * On the main thread. Also called by the player page, the start page and the buttons: whatever went
     * wrong before, it looks again from the beginning.
     */
    fun connect() {
        val manager = app.getSystemService(MediaSessionManager::class.java)
        manager.removeOnActiveSessionsChangedListener(sessionsChanged)
        isConnected = false
        if (!isAllowed(app)) return follow(null)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, MusicListener.component(app), main)
            isConnected = true
        } catch (e: SecurityException) {
            // The access was taken away in this moment
            note("refused: ${e.message}")
            return follow(null)
        }
        look("connected")
    }

    fun disconnect() {
        note("disconnected")
        app.getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsChanged)
        isConnected = false
        follow(null)
    }

    /** Asks for all players again */
    private fun look(why: String) {
        if (!isConnected) return
        try {
            choose(app.getSystemService(MediaSessionManager::class.java).getActiveSessions(MusicListener.component(app)), why)
        } catch (e: SecurityException) {
            note("refused: ${e.message}")
        }
    }

    /**
     * A second way to notice that music has started: a phone says so whenever any app begins to play,
     * also if the players themselves were missed.
     */
    private val soundsChanged = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
            if (_song.value != null && state.value?.state == android.media.session.PlaybackState.STATE_PLAYING) return
            main.removeCallbacks(lookSoon)
            main.postDelayed(lookSoon, 600)
        }
    }
    private val lookSoon = Runnable { look("sound") }

    private fun choose(sessions: List<MediaController>, why: String) {
        val players = musicApps()
        val known = sessions.filter { it.packageName in players }
        val current = follower?.controller
        val next = known.firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
            ?: known.firstOrNull { it.sessionToken == current?.sessionToken }
            ?: known.firstOrNull()
        note("$why: ${sessions.size} players, ${known.size} for music" + if (next == null) "" else ", ${next.packageName}")
        follow(next)
    }

    private fun musicApps(): Set<String> = listOf(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), Intent("android.intent.action.MUSIC_PLAYER"),
    ).flatMap { intent -> app.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName } }.toSet()

    /** One for each player that is followed: what an earlier one still says does not count anymore */
    private class Follower(val controller: MediaController) : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { if (follower === this) show(metadata) }
        override fun onPlaybackStateChanged(new: android.media.session.PlaybackState?) { if (follower === this) state.value = new }
        override fun onSessionDestroyed() {
            if (follower !== this) return
            follow(null)
            // It may have started a new one already
            look("ended")
        }
    }

    private var follower: Follower? = null

    private fun follow(next: MediaController?) {
        val current = follower
        if (next != null && next.sessionToken == current?.controller?.sessionToken) {
            // The same one: what it shows may have been missed
            state.value = next.playbackState
            return show(next.metadata)
        }
        current?.controller?.unregisterCallback(current)
        main.removeCallbacks(showLater)
        if (next == null) {
            follower = null
            controller.value = null
            _song.value = null
            state.value = null
            return
        }
        lastPlayer = next.packageName
        val new = Follower(next)
        follower = new
        controller.value = next
        next.registerCallback(new, main)
        state.value = next.playbackState
        show(next.metadata)
    }

    /** Some players name the song only a moment after they have started */
    private val showLater = Runnable { follower?.controller?.metadata?.let { show(it, isLate = true) } }

    private fun show(metadata: MediaMetadata?, isLate: Boolean = false) {
        main.removeCallbacks(showLater)
        val player = controller.value?.packageName
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (metadata == null || player == null || title.isNullOrBlank()) {
            _song.value = null
            if (player != null && !isLate) {
                note("no title yet")
                main.postDelayed(showLater, 1500)
            }
            return
        }
        _song.value = Song(
            title = title,
            artist = (metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)).orEmpty(),
            album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() },
            duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 },
            source = controller.value?.queueTitle?.toString()?.takeIf { it.isNotBlank() },
            coverKey = Covers.key(metadata),
            player = player,
        )
    }

    // ---- for finding mistakes: what has happened lately, without any titles

    private val notes = ArrayDeque<String>()

    @Synchronized
    fun note(text: String) {
        notes.addLast(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date()) + " " + text)
        while (notes.size > 40) notes.removeFirst()
    }

    @Synchronized
    fun report(): String = buildString {
        appendLine("Orbl Lyrics ${app.packageManager.getPackageInfo(app.packageName, 0).versionName}, Android ${Build.VERSION.RELEASE}, ${Build.MODEL}")
        appendLine("allowed ${isAllowed(app)}, connected $isConnected, song ${_song.value != null}, state ${state.value?.state}")
        try {
            for (it in app.getSystemService(MediaSessionManager::class.java).getActiveSessions(MusicListener.component(app)))
                appendLine("- ${it.packageName}: state ${it.playbackState?.state}, title ${it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != null}, music app ${it.packageName in musicApps()}")
        } catch (e: SecurityException) {
            appendLine("- ${e.message}")
        }
        for (it in notes) appendLine(it)
    }

    var lastPlayer: String?
        get() = app.getSharedPreferences("music", Context.MODE_PRIVATE).getString("player", null)
        private set(value) {
            if (value != lastPlayer) app.getSharedPreferences("music", Context.MODE_PRIVATE).edit { putString("player", value) }
        }

    // ---- what is shown

    val title: Flow<String?> = _song.map { it?.title }.distinctUntilChanged()
    val artist: Flow<String?> = _song.map { it?.artist }.distinctUntilChanged()
    val duration: Flow<Long?> = _song.map { it?.duration }.distinctUntilChanged()
    val queueTitle: Flow<String?> = _song.map { it?.source }.distinctUntilChanged()

    val track: Flow<Track?> = _song.map { song ->
        song?.takeIf { it.artist.isNotBlank() }?.let { Track(it.title, it.artist, it.album, it.duration) }
    }.distinctUntilChanged()

    val playbackState: Flow<PlaybackState> = state.map {
        when (it?.state) {
            android.media.session.PlaybackState.STATE_PLAYING -> PlaybackState.Playing
            android.media.session.PlaybackState.STATE_PAUSED -> PlaybackState.Paused
            else -> PlaybackState.Stopped
        }
    }.distinctUntilChanged()

    val clock: Flow<PlaybackClock?> = state.map { state ->
        if (state == null || state.position < 0) null
        else PlaybackClock(
            position = state.position,
            updateTime = state.lastPositionUpdateTime,
            speed = if (state.state == android.media.session.PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) state.playbackSpeed else 0f,
        )
    }

    val supportedActions: Flow<SupportedActions> = state.map {
        if (it == null) SupportedActions() else SupportedActions(null, it.actions, it.customActions)
    }.distinctUntilChanged()

    /** The one cover for the player page. It is let go as soon as nobody looks at it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val albumArt: Flow<Bitmap?> = _song.map { it?.coverKey }.distinctUntilChanged()
        .mapLatest { if (it == null) null else cover(PageCover) }
        .shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 1000, replayExpirationMillis = 0), 1)

    /** A new copy of the current cover, of at most [size] pixels */
    suspend fun cover(size: Int): Bitmap? = withContext(Dispatchers.IO) {
        controller.value?.metadata?.let { Covers.load(app, it, size) }
    }

    /** As sharp as covers usually are. Larger ones only take memory. */
    private const val PageCover = 720

    // ---- shuffle, repeat and where it plays, only while the page is open

    @OptIn(ExperimentalCoroutinesApi::class)
    private val modes: Flow<StandardPlayModes> = controller.flatMapLatest { controller ->
        if (controller == null) return@flatMapLatest flowOf(StandardPlayModes())
        callbackFlow {
            send(StandardPlayModes())
            val compat = MediaControllerCompat(app, MediaSessionCompat.Token.fromToken(controller.sessionToken))
            fun update() { trySend(StandardPlayModes(compat.shuffleMode, compat.repeatMode)) }
            val callback = object : MediaControllerCompat.Callback() {
                override fun onSessionReady() = update()
                override fun onShuffleModeChanged(shuffleMode: Int) = update()
                override fun onRepeatModeChanged(repeatMode: Int) = update()
            }
            compat.registerCallback(callback, main)
            compatController = compat
            awaitClose {
                compat.unregisterCallback(callback)
                if (compatController === compat) compatController = null
            }
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(), 1)

    @Volatile
    private var compatController: MediaControllerCompat? = null

    val shuffleMode: Flow<PlayMode?> = combine(state, modes) { state, modes -> state?.let { shuffleMode(it.actions, it.customActions, modes) } }
    val repeatMode: Flow<PlayMode?> = combine(state, modes) { state, modes -> state?.let { repeatMode(it.actions, it.customActions, modes) } }

    @OptIn(ExperimentalCoroutinesApi::class)
    val playbackDevice: Flow<PlaybackDevice?> = controller.flatMapLatest { if (it == null) flowOf(null) else playbackDevice(app, it) }

    // ---- buttons

    fun togglePause() {
        val controls = controller.value?.transportControls ?: return mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        if (state.value?.state == android.media.session.PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
    }

    fun play() = controller.value?.transportControls?.play() ?: mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
    fun pause() { controller.value?.transportControls?.pause() }
    fun next() = controller.value?.transportControls?.skipToNext() ?: mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = controller.value?.transportControls?.skipToPrevious() ?: mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun seekTo(position: Long) { controller.value?.transportControls?.seekTo(position) }

    private var lastKey = -1000L

    /** Reaches the last player even if it has stopped */
    private fun mediaKey(code: Int) {
        // It could come back through the driving player, and go round in circles
        val now = SystemClock.elapsedRealtime()
        if (now - lastKey < 1000) return
        lastKey = now
        val audio = app.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun toggleShuffle(mode: PlayMode?) = when (mode) {
        is PlayMode.Custom -> custom(mode)
        is PlayMode.Standard -> compatController?.transportControls?.setShuffleMode(
            if (mode.state == PlayMode.State.Off) PlaybackStateCompat.SHUFFLE_MODE_ALL else PlaybackStateCompat.SHUFFLE_MODE_NONE
        ) ?: Unit
        null -> {}
    }

    fun cycleRepeat(mode: PlayMode?) = when (mode) {
        is PlayMode.Custom -> custom(mode)
        is PlayMode.Standard -> compatController?.transportControls?.setRepeatMode(
            when (mode.state) {
                PlayMode.State.Off -> PlaybackStateCompat.REPEAT_MODE_ALL
                PlayMode.State.On -> PlaybackStateCompat.REPEAT_MODE_ONE
                PlayMode.State.One -> PlaybackStateCompat.REPEAT_MODE_NONE
            }
        ) ?: Unit
        null -> {}
    }

    private fun custom(mode: PlayMode.Custom) {
        controller.value?.transportControls?.sendCustomAction(mode.action.action, mode.action.extras)
    }

    /** The app that plays, or the one that played last */
    fun openPlayer(context: Context) {
        val session = controller.value?.sessionActivity
        if (session != null) try {
            if (Build.VERSION.SDK_INT >= 34) session.send(
                context, 0, null, null, null, null,
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle(),
            ) else session.send()
            return
        } catch (_: PendingIntent.CanceledException) {
        }
        playerIntent()?.let { context.startActivity(it) }
    }

    fun playerIntent(): Intent? = lastPlayer?.let { app.packageManager.getLaunchIntentForPackage(it) }?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
