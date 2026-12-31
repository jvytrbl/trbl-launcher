package com.jvytrbl.lyrics.car

import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.jvytrbl.lyrics.music.Music
import com.jvytrbl.lyrics.music.PlaybackState
import com.jvytrbl.lyrics.player.PlayerVM
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * The lyrics page on the screen of a car. Android Auto only opens it while the car is parked, and that
 * is how it should be: nobody can read along and drive.
 */
@RequiresApi(35)
class CarActivity : ComponentActivity() {
    private val vm: PlayerVM by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        val view = CarView(this, object : CarButtons {
            override fun previous() { Music.previous() }
            override fun toggle() { Music.togglePause() }
            override fun next() { Music.next() }
            override fun seek(to: Long) = Music.seekTo(to)
            override fun close() = finishAndRemoveTask()
        })
        setContentView(view)
        window.insetsController?.run {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.systemBars())
        }
        // Nothing is followed, and the cover is let go, as soon as the page is not seen anymore
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    val covers = Music.albumArt.map { it to softColors(it) }.flowOn(Dispatchers.Default)
                    combine(Music.song, covers.onStart { emit(null to softColors(null)) }) { song, (art, soft) ->
                        song?.let { CarSong(it.title, it.artist, art, it.duration ?: 0, soft) }
                    }.collect { view.song = it }
                }
                launch { vm.lyrics.collect { view.lyrics = it } }
                launch { vm.clock.collect { view.clock = it } }
                launch { Music.playbackState.collect { view.isPlaying = it == PlaybackState.Playing } }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Music.note("car page opened")
        Music.connect()
    }

    override fun onStop() {
        Music.note("car page closed")
        super.onStop()
    }
}
