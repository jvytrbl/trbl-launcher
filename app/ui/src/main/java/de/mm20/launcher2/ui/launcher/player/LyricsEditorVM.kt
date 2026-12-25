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

    /** How many lines came in with their times, and how many of them with those of their words */
    var received by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    private var hasPasted = false

    /**
     * Pasted text or a file. It replaces what was there: only plain text that is pasted piece by piece
     * is put together.
     * @return true if it came with times and is ready to be saved
     */
    fun takeIn(new: String, isPiece: Boolean): Boolean {
        val lines = OwnLyrics.read(new)
        received = null
        if (lines.isNotEmpty() && lines.all { it.start != null }) {
            load(lines)
            hasPasted = false
            if (!useText()) return false
            received = lines.size to lines.count { it.words != null }
            return true
        }
        text = if (isPiece && hasPasted && text.isNotBlank()) text.trimEnd() + "\n" + new else new
        hasPasted = isPiece
        return false
    }

    /** Takes over the text. False if there is none. */
    fun useText(): Boolean {
        val new = OwnLyrics.keepTimes(lines, OwnLyrics.read(text))
        if (new.isEmpty()) return false
        load(new)
        shift = 0
        selected = -1
        estimated = emptySet()
        next = new.indexOfFirst { it.start == null }.coerceAtLeast(0)
        isTapping = false
        step = if (new.all { it.start != null }) Step.Check else Step.Tap
        return true
    }

    /** The lines whose time is only an estimate, because their moment was missed */
    var estimated by mutableStateOf(emptySet<Int>())
        private set

    /** The one line that is adjusted, or -1 for all of them together */
    var selected by mutableIntStateOf(-1)

    /** Opens lyrics that already have their times, to adjust them */
    fun check() {
        if (lines.isEmpty() || lines.any { it.start == null }) return
        selected = -1
        step = Step.Check
    }

    /** @return where the song has to go, a little before the line, to find the way in */
    fun startTapping(from: Int = next): Long {
        applyShift()
        next = from.coerceIn(0, lines.lastIndex.coerceAtLeast(0))
        step = Step.Tap
        isTapping = true
        selected = -1
        if (next == 0) return 0L
        val before = lines[next].start ?: lastStart() ?: 0L
        return (before - LeadIn).coerceAtLeast(0L)
    }

    private fun lastStart() = lines.take(next).lastOrNull { it.start != null }?.start

    /** @return true if that was the last line */
    fun tap(position: Long, songEnd: Long? = null): Boolean {
        if (!isTapping || next > lines.lastIndex) return false
        setStart(next, maxOf(position - Reaction, (lastStart() ?: -MinGap) + MinGap, 0L))
        return goOn(songEnd)
    }

    /** The moment of this line was missed. It gets a time from the ones around it. */
    fun miss(songEnd: Long? = null): Boolean {
        if (!isTapping || next > lines.lastIndex) return false
        setStart(next, null)
        return goOn(songEnd)
    }

    private fun goOn(songEnd: Long?): Boolean {
        next++
        if (next <= lines.lastIndex) return false
        finish(songEnd)
        return true
    }

    /** Ends tapping, also in the middle: the lines after it keep their times, or get estimated ones */
    fun finish(songEnd: Long? = null) {
        // Old times that are now before what was just tapped cannot be right anymore
        val last = lastStart() ?: -1L
        val kept = lines.mapIndexed { i, l -> if (i >= next && (l.start ?: 0L) <= last) l.copy(start = null) else l }
        if (kept.all { it.start == null }) {
            // Nothing to go by: from the beginning
            next = 0
            isTapping = false
            return
        }
        estimated = estimated.filter { it >= next && kept.getOrNull(it)?.start != null }.toSet() + kept.indices.filter { kept[it].start == null }
        lines = OwnLyrics.estimate(kept, songEnd)
        next = next.coerceAtMost(lines.lastIndex)
        isTapping = false
        selected = -1
        step = Step.Check
    }

    private fun setStart(index: Int, start: Long?) {
        lines = lines.mapIndexed { i, line -> if (i == index) line.copy(start = start) else line }
    }

    fun undo(): Long = startTapping(next - 1)

    /** When a line begins, with the shift of all lines */
    fun startOf(index: Int): Long = ((lines.getOrNull(index)?.start ?: 0L) + shift).coerceAtLeast(0L)

    /** Moves the selected line, or all of them. A line stays between the ones around it. */
    fun moveBy(by: Long) {
        if (selected < 0) shiftBy(by) else moveTo(startOf(selected) + by)
    }

    /** The selected line begins at [position] */
    fun moveTo(position: Long) {
        val index = selected
        if (index !in lines.indices) return
        val from = (lines.getOrNull(index - 1)?.start ?: -MinGap) + MinGap
        val to = (lines.getOrNull(index + 1)?.start ?: Long.MAX_VALUE) - MinGap
        setStart(index, (position - shift).coerceAtMost(to).coerceAtLeast(maxOf(from, 0L)))
        estimated = estimated - index
    }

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
            if (state.text.isBlank()) {
                state.load(lines)
                // Back to where it was left, to make it better
                if (own != null) state.check()
            }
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
