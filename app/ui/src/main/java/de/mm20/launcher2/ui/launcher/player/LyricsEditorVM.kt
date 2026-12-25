package de.mm20.launcher2.ui.launcher.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.music.LyricsRepository
import de.mm20.launcher2.music.MusicService
import de.mm20.launcher2.music.OwnLine
import de.mm20.launcher2.music.OwnLyrics
import de.mm20.launcher2.music.Track
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.IOException

/** The text of a song and the time of each line. Knows nothing of the screen or the player. */
internal class LyricsEditorState {
    enum class Step { Text, Tap, Check }

    var step by mutableStateOf(Step.Text)
    var text by mutableStateOf("")
    var lines by mutableStateOf(emptyList<OwnLine>())
        private set

    /** The line that waits for a tap */
    var next by mutableIntStateOf(0)
        private set
    var isTapping by mutableStateOf(false)
        private set

    /** All lines this much later, or earlier if below zero */
    var shift by mutableLongStateOf(0L)
        private set

    fun load(from: List<OwnLine>) {
        lines = from
        text = from.joinToString("\n") { it.text }
    }

    /** Takes over the text. False if there is none. */
    fun useText(): Boolean {
        val new = OwnLyrics.keepTimes(lines, OwnLyrics.read(text))
        if (new.isEmpty()) return false
        load(new)
        shift = 0
        next = new.indexOfFirst { it.start == null }.coerceAtLeast(0)
        isTapping = false
        step = if (new.all { it.start != null }) Step.Check else Step.Tap
        return true
    }

    /** @return where the song has to go, a little before the line, to find the way in */
    fun startTapping(from: Int = next): Long {
        applyShift()
        next = from.coerceIn(0, lines.lastIndex.coerceAtLeast(0))
        step = Step.Tap
        isTapping = true
        val before = if (next == 0) return 0L else lines[next].start ?: lines[next - 1].start ?: 0L
        return (before - LeadIn).coerceAtLeast(0L)
    }

    /** @return true if that was the last line */
    fun tap(position: Long): Boolean {
        if (!isTapping || next > lines.lastIndex) return false
        val start = maxOf(position - Reaction, (lines.getOrNull(next - 1)?.start ?: -MinGap) + MinGap, 0L)
        lines = lines.mapIndexed { i, line -> if (i == next) line.copy(start = start) else line }
        next++
        if (next <= lines.lastIndex) return false
        next = lines.lastIndex
        isTapping = false
        step = Step.Check
        return true
    }

    fun undo(): Long = startTapping(next - 1)

    fun shiftBy(by: Long) { shift = (shift + by).coerceIn(-5000L, 5000L) }

    /** What is saved: with the shift, and with times only if every line has one */
    fun result(): String = OwnLyrics.write(shifted())
    private fun shifted() = lines.map { l -> l.copy(start = l.start?.let { (it + shift).coerceAtLeast(0L) }) }
    private fun applyShift() { lines = shifted(); shift = 0 }

    companion object {
        /** People tap a moment after they hear it */
        const val Reaction = 120L
        const val MinGap = 100L
        const val LeadIn = 3500L
    }
}

class LyricsEditorVM : ViewModel(), KoinComponent {
    private val musicService: MusicService by inject()
    private val repository: LyricsRepository by inject()

    internal val state = LyricsEditorState()
    val clock = musicService.clock
    val playing = musicService.track.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** The song that was playing when the editor was opened. It stays, whatever plays next. */
    var song by mutableStateOf<Track?>(null)
        private set
    var hasOwn by mutableStateOf(false)
        private set
    var hasFailed by mutableStateOf(false)

    init {
        viewModelScope.launch {
            val track = musicService.track.filterNotNull().first()
            val own = repository.getOwnLyrics(track)
            val lines = if (own != null) OwnLyrics.read(own) else try {
                // Those found online, to correct them or to add the times
                repository.getLyrics(track)?.let { OwnLyrics.of(it) }.orEmpty()
            } catch (_: IOException) {
                emptyList()
            }
            hasOwn = own != null
            if (state.text.isBlank()) state.load(lines)
            song = track
        }
    }

    fun save(text: String? = state.result(), then: () -> Unit = {}) {
        val track = song ?: return
        viewModelScope.launch {
            try {
                repository.setOwnLyrics(track, text)
                hasOwn = text != null
                hasFailed = false
                then()
            } catch (_: IOException) {
                hasFailed = true
            }
        }
    }
}
