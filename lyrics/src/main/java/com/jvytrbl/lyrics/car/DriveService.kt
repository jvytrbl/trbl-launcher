package com.jvytrbl.lyrics.car

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat.MediaItem
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import com.jvytrbl.lyrics.R
import com.jvytrbl.lyrics.music.Music
import com.jvytrbl.lyrics.music.PlaybackState
import com.jvytrbl.lyrics.music.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The player on the screen of a car, also while it drives. Android Auto draws it. This hands over the
 * song and a picture, and passes the buttons on to the app that plays. It never makes a sound itself,
 * and it never hands over any lyrics: nobody can read along and drive.
 *
 * It only exists while the car is connected.
 */
class DriveService : MediaBrowserServiceCompat() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSessionCompat

    override fun onCreate() {
        super.onCreate()
        Music.note("driving player connected")
        session = MediaSessionCompat(this, "Orbl Lyrics")
        session.setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() = Music.play()
            override fun onPause() = Music.pause()
            override fun onStop() = Music.pause()
            override fun onSkipToNext() { Music.next() }
            override fun onSkipToPrevious() { Music.previous() }
            override fun onSeekTo(pos: Long) = Music.seekTo(pos)
            override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) = Music.play()
            override fun onPlayFromSearch(query: String?, extras: Bundle?) = Music.play()
        })
        session.isActive = true
        sessionToken = session.sessionToken
        Music.connect()
        scope.launch {
            Music.song.collectLatest { song ->
                // The name at once, and the picture as soon as it is there
                show(song, null)
                notifyChildrenChanged(Root)
                val picture = withContext(Dispatchers.Default) { glassCover(if (song == null) null else Music.cover(CoverPixels)) }
                show(song, picture)
            }
        }
        scope.launch {
            combine(Music.playbackState, Music.clock) { state, clock -> state to clock }.collect { (state, clock) ->
                val isPlaying = state == PlaybackState.Playing
                session.setPlaybackState(
                    PlaybackStateCompat.Builder().setActions(Actions).setState(
                        if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                        clock?.currentPosition()?.coerceAtLeast(0) ?: PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                        if (isPlaying) clock?.speed ?: 1f else 0f,
                    ).build()
                )
            }
        }
    }

    override fun onDestroy() {
        Music.note("driving player disconnected")
        scope.cancel()
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    private fun show(song: Song?, picture: Bitmap?) {
        val title = song?.title ?: getString(R.string.widget_rest)
        val artist = song?.artist ?: getString(if (Music.isAllowed(this)) R.string.car_start_music else R.string.car_allow)
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, song?.album)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, song?.duration ?: -1)
                .apply { if (picture != null) putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, picture) }
                .build()
        )
    }

    /** What plays is only told to the car */
    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot? {
        val isCar = clientPackageName == AndroidAuto
        Music.note("driving player asked by $clientPackageName")
        return if (isCar) BrowserRoot(Root, null) else null
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaItem>>) {
        val song = Music.song.value
        val item = MediaDescriptionCompat.Builder().setMediaId("now")
            .setTitle(song?.title ?: getString(R.string.widget_rest)).setSubtitle(song?.artist).build()
        result.sendResult(if (parentId == Root) mutableListOf(MediaItem(item, MediaItem.FLAG_PLAYABLE)) else mutableListOf())
    }

    companion object {
        private const val AndroidAuto = "com.google.android.projection.gearhead"
        private const val Root = "root"
        private const val CoverPixels = 480
        private const val Actions = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SEEK_TO or PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or
            PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH

        /** The car does not see it at all while it is off */
        fun isOn(context: Context) = context.packageManager
            .getComponentEnabledSetting(ComponentName(context, DriveService::class.java)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        fun turn(context: Context, on: Boolean) = context.packageManager.setComponentEnabledSetting(
            ComponentName(context, DriveService::class.java),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
