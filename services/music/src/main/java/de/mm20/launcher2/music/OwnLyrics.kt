package de.mm20.launcher2.music

import android.util.Log
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** A line of lyrics, and when it begins, if that is known */
data class OwnLine(val text: String, val start: Long? = null)

/** Lyrics that somebody has pasted or written, and the times that were tapped for them */
object OwnLyrics {
    const val MaxLength = 100_000

    private val Heading = Regex("""\[[^\]]*]""")
    private val WordTime = Regex("""<\d+:\d+(?:[.:]\d+)?>""")

    /** The lines that are sung, with times if there are any. Without headings such as [Chorus]. */
    fun read(text: String): List<OwnLine> {
        val clean = text.take(MaxLength).replace("\uFEFF", "")
        if (clean.contains("<tt")) parseTtml(clean)?.let { return of(it) }
        if (LrcTime.containsMatchIn(clean)) {
            return lrcLines(clean.replace(WordTime, "")).map { OwnLine(it.text, it.start) }
        }
        return clean.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !Heading.matches(it) }
            .map { OwnLine(it) }
    }

    fun of(lyrics: Lyrics): List<OwnLine> = lyrics.lines
        .filter { !it.isInterlude && !it.isBackground }
        .map { OwnLine(it.text, it.start.takeIf { lyrics.isSynced }) }

    /** With times only if every line has one */
    fun write(lines: List<OwnLine>): String {
        if (lines.any { it.start == null }) return lines.joinToString("\n") { it.text }
        var last = -1L
        return lines.joinToString("\n") {
            // Never before the line above, also if only a part was tapped again
            val start = maxOf(it.start!!, last + 10, 0L) / 10 * 10
            last = start
            "[%02d:%02d.%02d]%s".format(java.util.Locale.ROOT, start / 60_000, start / 1000 % 60, start / 10 % 100, it.text)
        }
    }

    fun parse(text: String): Lyrics? {
        if (text.contains("<tt")) return parseTtml(text)
        if (!LrcTime.containsMatchIn(text)) return parsePlainLyrics(text)
        return lrcLines(text).map { it.withWordTimes() }.toSyncedLyrics()
    }

    /**
     * Keeps the times of the lines that are still the same after the text was changed: those from the
     * beginning to the first change, and from the last one to the end.
     */
    fun keepTimes(old: List<OwnLine>, new: List<OwnLine>): List<OwnLine> {
        if (new.any { it.start != null }) return new
        val same = minOf(old.size, new.size)
        val first = (0 until same).firstOrNull { old[it].text != new[it].text } ?: same
        val last = (0 until same - first).firstOrNull { old[old.lastIndex - it].text != new[new.lastIndex - it].text } ?: (same - first)
        return new.mapIndexed { i, line ->
            when {
                i < first -> line.copy(start = old[i].start)
                i >= new.size - last -> line.copy(start = old[i - new.size + old.size].start)
                else -> line
            }
        }
    }

    /**
     * Gives the lines without a time one that is likely, between those that have one: longer lines
     * take longer. After the last known one, they go on at the speed of the others.
     */
    fun estimate(lines: List<OwnLine>, songEnd: Long? = null): List<OwnLine> {
        val known = lines.indices.filter { lines[it].start != null }
        if (known.isEmpty() || known.size == lines.size) return lines
        // Up to the beginning of each line, how much is sung
        val before = lines.runningFold(0f) { sum, line -> sum + line.text.length + 6 }
        val speeds = known.zipWithNext { a, b -> (lines[b].start!! - lines[a].start!!) / (before[b] - before[a]) }.filter { it > 0 }.sorted()
        // The middle one, as pauses would make all of them slow
        val speed = speeds.getOrNull(speeds.size / 2) ?: 90f
        return lines.mapIndexed { i, line ->
            if (line.start != null) return@mapIndexed line
            val left = known.lastOrNull { it < i }
            val right = known.firstOrNull { it > i }
            val start = when {
                left != null && right != null -> {
                    val part = (before[i] - before[left]) / (before[right] - before[left])
                    lines[left].start!! + ((lines[right].start!! - lines[left].start!!) * part).toLong()
                }
                left != null -> {
                    val end = lines[left].start!! + (speed * (before[i] - before[left])).toLong()
                    if (songEnd != null && songEnd > lines[left].start!!) {
                        // All of the rest has to fit before the song ends
                        val room = (songEnd - lines[left].start!!) / (before.last() - before[left])
                        lines[left].start!! + (minOf(speed, room) * (before[i] - before[left])).toLong()
                    } else end
                }
                else -> lines[right!!].start!! - (speed * (before[right] - before[i])).toLong()
            }
            line.copy(start = start.coerceAtLeast(0L))
        }
    }

    /**
     * Nobody taps every word, so they are spread over the time of the line: longer words take longer,
     * and a line is not sung slower only because a pause follows.
     */
    internal fun Lyrics.Line.withWordTimes(): Lyrics.Line {
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty() || end <= start) return this
        val sung = minOf(end - start, 500L + words.sumOf { 260L + 45L * it.length })
        val weights = words.map { it.length + 2.5f }
        val sum = weights.sum()
        var before = 0f
        val syllables = words.mapIndexed { i, word ->
            val from = start + (sung * before / sum).toLong()
            before += weights[i]
            Lyrics.Syllable(if (i < words.lastIndex) "$word " else word, from, start + (sung * before / sum).toLong())
        }
        return copy(text = words.joinToString(" "), end = start + sung, syllables = syllables)
    }
}

/** One file for each song, found by its title and first artist. Never leaves the phone, except in a backup. */
internal class OwnLyricsStore(private val dir: File) {

    private fun file(track: Track): File {
        val key = "${track.title.withoutAdditions()}\n${track.artist.firstArtist()}".trim().lowercase()
        return File(dir, MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) })
    }

    fun read(track: Track): String? = try {
        file(track).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    } catch (e: IOException) {
        Log.w("MM20", "Could not read own lyrics", e)
        null
    }

    /** @throws IOException if there is no room, for example */
    fun write(track: Track, text: String?) {
        val file = file(track)
        if (text.isNullOrBlank()) {
            file.delete()
            return
        }
        dir.mkdirs()
        // Not half a file, if the phone turns off in this moment
        val new = File(dir, file.name + ".new")
        new.writeText(text.take(OwnLyrics.MaxLength))
        if (!new.renameTo(file)) throw IOException("Could not save own lyrics")
    }

    fun backup(to: File) {
        dir.listFiles().orEmpty().filter { Name.matches(it.name) }.forEach { it.copyTo(File(to, Prefix + it.name), overwrite = true) }
    }

    fun restore(from: File) {
        dir.mkdirs()
        from.listFiles().orEmpty()
            .filter { it.name.startsWith(Prefix) && Name.matches(it.name.removePrefix(Prefix)) }
            .forEach { it.copyTo(File(dir, it.name.removePrefix(Prefix)), overwrite = true) }
    }

    private companion object {
        const val Prefix = "lyrics-"
        val Name = Regex("[0-9a-f]{64}")
    }
}
