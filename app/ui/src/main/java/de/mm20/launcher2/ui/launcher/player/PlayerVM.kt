package de.mm20.launcher2.ui.launcher.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.music.Lyrics
import de.mm20.launcher2.music.LyricsRepository
import de.mm20.launcher2.music.MusicService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.IOException

sealed interface LyricsState {
    data object Loading : LyricsState
    data object NotFound : LyricsState
    data object Error : LyricsState
    data class Found(val lyrics: Lyrics) : LyricsState
}

class PlayerVM : ViewModel(), KoinComponent {
    private val musicService: MusicService by inject()
    private val lyricsRepository: LyricsRepository by inject()

    val clock = musicService.clock

    private val attempt = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val lyrics = combine(musicService.track, attempt, lyricsRepository.ownChanges) { track, attempt, own -> track to attempt + own }
        .transformLatest { (track, _) ->
            if (track == null) {
                emit(LyricsState.NotFound)
                return@transformLatest
            }
            emit(LyricsState.Loading)
            // Do not look up songs that are only skipped
            delay(300)
            emit(
                try {
                    lyricsRepository.getLyrics(track)?.let { LyricsState.Found(it) }
                        ?: LyricsState.NotFound
                } catch (_: IOException) {
                    LyricsState.Error
                }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LyricsState.Loading)

    fun retryLyrics() {
        attempt.value++
    }
}
