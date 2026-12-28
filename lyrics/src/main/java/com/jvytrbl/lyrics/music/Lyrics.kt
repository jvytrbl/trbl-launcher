package com.jvytrbl.lyrics.music

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.StringReader

/**
 * @param isSynced whether the lines have times
 * @param isOwn whether somebody has added them on this phone
 */
data class Lyrics(val lines: List<Line>, val isSynced: Boolean, val isOwn: Boolean = false) {

    /** All times are in milliseconds. */
    data class Line(
        val text: String,
        val start: Long,
        val end: Long,
        /** Empty if only the time of the whole line is known. Their texts add up to [text]. */
        val syllables: List<Syllable> = emptyList(),
        val isBackground: Boolean = false,
        /** Sung by someone else than the first singer */
        val isSecondSinger: Boolean = false,
    ) {
        /** Longer pause without lyrics */
        val isInterlude get() = text.isEmpty()
    }

    data class Syllable(val text: String, val start: Long, val end: Long)

    val hasSyllables get() = lines.any { it.syllables.isNotEmpty() }

    /** The last main line that has started at [position], or -1 */
    fun lineAt(position: Long): Int {
        if (!isSynced) return -1
        return lines.indexOfLast { it.start <= position && !it.isBackground }
    }
}

data class Track(
    val title: String,
    val artist: String,
    val album: String?,
    val duration: Long?,
)

private const val MinInterlude = 5000L

internal fun List<Lyrics.Line>.toSyncedLyrics(): Lyrics? {
    if (isEmpty()) return null
    val result = mutableListOf<Lyrics.Line>()
    var lastEnd = 0L
    for (line in sortedBy { it.start }) {
        if (line.start - lastEnd >= MinInterlude) {
            result += Lyrics.Line("", lastEnd, line.start)
        }
        result += line
        lastEnd = maxOf(lastEnd, line.end)
    }
    return Lyrics(result, isSynced = true)
}

internal fun parsePlainLyrics(text: String): Lyrics? {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return null
    return Lyrics(lines.map { Lyrics.Line(it, 0, 0) }, isSynced = false)
}

internal val LrcTime = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")

internal fun parseLrc(text: String): Lyrics? = lrcLines(text).toSyncedLyrics()

internal fun lrcLines(text: String): List<Lyrics.Line> {
    val entries = text.lines().flatMap { line ->
        val content = line.replace(LrcTime, "").trim()
        LrcTime.findAll(line).map {
            val (minutes, seconds, fraction) = it.destructured
            val start = minutes.toLong() * 60_000 + seconds.toLong() * 1000 +
                    fraction.padEnd(3, '0').toLong()
            start to content
        }
    }.sortedBy { it.first }
    return entries.mapIndexedNotNull { i, (start, content) ->
        // A time without text marks the end of the previous line
        if (content.isEmpty()) return@mapIndexedNotNull null
        Lyrics.Line(content, start, entries.getOrNull(i + 1)?.first ?: (start + MinInterlude))
    }
}

/** Duration of the song that the lyrics were made for */
internal fun ttmlDuration(ttml: String): Long? =
    Regex("""<body[^>]*\sdur="([^"]+)"""").find(ttml)?.let { parseTtmlTime(it.groupValues[1]) }

internal fun parseTtmlTime(time: String?): Long? {
    if (time == null) return null
    if (time.endsWith("ms")) return time.dropLast(2).toDoubleOrNull()?.toLong()
    var seconds = 0.0
    for (part in time.removeSuffix("s").split(':')) {
        seconds = seconds * 60 + (part.toDoubleOrNull() ?: return null)
    }
    return Math.round(seconds * 1000)
}

internal fun parseTtml(ttml: String): Lyrics? {
    return try {
        TtmlReader(ttml).read().toSyncedLyrics()
    } catch (_: XmlPullParserException) {
        null
    }
}

private class TtmlReader(ttml: String) {
    private val parser = Xml.newPullParser().apply { setInput(StringReader(ttml)) }
    private val lines = mutableListOf<Lyrics.Line>()
    private var firstSinger: String? = null

    fun read(): List<Lyrics.Line> {
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && localName() == "p") readLine()
        }
        return lines
    }

    private class Span(val start: Long?, val end: Long?, val isBackground: Boolean, val skip: Boolean)

    private fun readLine() {
        val start = parseTtmlTime(attribute("begin"))
        val end = parseTtmlTime(attribute("end"))
        val singer = attribute("agent")
        if (firstSinger == null) firstSinger = singer
        // v1000 stands for everyone together
        val isSecondSinger = singer != null && singer != firstSinger && singer != "v1000"

        val plain = StringBuilder()
        val main = mutableListOf<Lyrics.Syllable>()
        val background = mutableListOf<Lyrics.Syllable>()
        val spans = ArrayDeque<Span>()
        while (true) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> {
                    val parent = spans.lastOrNull()
                    val role = attribute("role")
                    if (localName() == "br") plain.append(' ')
                    spans += Span(
                        start = parseTtmlTime(attribute("begin")),
                        end = parseTtmlTime(attribute("end")),
                        isBackground = parent?.isBackground == true || role == "x-bg",
                        // Translations and pronunciations
                        skip = parent?.skip == true || (role != null && role != "x-bg"),
                    )
                }

                XmlPullParser.END_TAG -> {
                    if (spans.isEmpty()) break
                    spans.removeLast()
                }

                XmlPullParser.TEXT -> {
                    val span = spans.lastOrNull()
                    val text = parser.text.replace(Whitespace, " ")
                    if (span?.skip == true) continue
                    val target = if (span?.isBackground == true) background else main
                    if (text.isBlank()) {
                        val last = target.lastOrNull()
                        if (last != null && !last.text.endsWith(' ')) {
                            target[target.lastIndex] = last.copy(text = last.text + " ")
                        }
                    } else if (span?.start != null && span.end != null) {
                        target += Lyrics.Syllable(text, span.start, span.end)
                    }
                    if (span?.isBackground != true) plain.append(text)
                }
            }
        }

        if (main.isNotEmpty()) {
            addLine(main, isBackground = false, isSecondSinger)
        } else if (start != null && end != null && plain.isNotBlank()) {
            lines += Lyrics.Line(
                plain.toString().replace(Whitespace, " ").trim(), start, end,
                isSecondSinger = isSecondSinger,
            )
        }
        if (background.isNotEmpty()) addLine(background, isBackground = true, isSecondSinger)
    }

    private fun addLine(
        syllables: MutableList<Lyrics.Syllable>,
        isBackground: Boolean,
        isSecondSinger: Boolean,
    ) {
        syllables[0] = syllables[0].let { it.copy(text = it.text.trimStart()) }
        syllables[syllables.lastIndex] = syllables.last().let { it.copy(text = it.text.trimEnd()) }
        lines += Lyrics.Line(
            text = syllables.joinToString("") { it.text },
            start = syllables.first().start,
            end = syllables.maxOf { it.end },
            syllables = syllables,
            isBackground = isBackground,
            isSecondSinger = isSecondSinger,
        )
    }

    private fun localName() = parser.name.substringAfter(':')

    private fun attribute(name: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i).substringAfter(':') == name) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private companion object {
        val Whitespace = Regex("\\s+")
    }
}
