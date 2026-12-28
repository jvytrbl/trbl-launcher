package com.jvytrbl.lyrics.player

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.jvytrbl.lyrics.music.Music
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the page shows of the player, and its buttons */
class PlayerControls : ViewModel() {
    val title = Music.title
    val artist = Music.artist
    val albumArt = Music.albumArt
    val playbackState = Music.playbackState
    val duration = Music.duration
    val supportedActions = Music.supportedActions
    val shuffleMode = Music.shuffleMode
    val repeatMode = Music.repeatMode
    val playbackDevice = Music.playbackDevice
    val queueTitle = Music.queueTitle
    val currentPlayerPackage get() = Music.song.value?.player

    fun skipPrevious() = Music.previous()
    fun skipNext() = Music.next()
    fun togglePause() = Music.togglePause()
    fun seekTo(position: Long) = Music.seekTo(position)
    fun toggleShuffle() { viewModelScope.launch { Music.toggleShuffle(shuffleMode.first()) } }
    fun cycleRepeat() { viewModelScope.launch { Music.cycleRepeat(repeatMode.first()) } }
    fun openPlayer(context: Context) = Music.openPlayer(context)
    fun openOutputSwitcher(activity: ComponentActivity) {
        activity.lifecycleScope.launch { showOutputSwitcher(activity, currentPlayerPackage) }
    }
}
