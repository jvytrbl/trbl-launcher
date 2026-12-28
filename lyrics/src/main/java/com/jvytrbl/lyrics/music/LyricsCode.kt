package com.jvytrbl.lyrics.music

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Lyrics that were scanned, and the song they were made for */
data class ScannedLyrics(val title: String, val artist: String, val text: String) {
    /** Whether they were made for [track]. Players and people write the same song a little differently. */
    fun isFor(track: Track): Boolean {
        fun same(a: String, b: String) = a.isBlank() || b.isBlank() || a.trim().equals(b.trim(), ignoreCase = true)
        return same(title.withoutAdditions(), track.title.withoutAdditions()) &&
            same(artist.firstArtist(), track.artist.firstArtist())
    }
}

/**
 * Puts lyrics together from the QR codes that Orbl Lyrics Studio shows one after the other. Each is
 * `ORBL1:<checksum of all>:<number>/<how many>:<part>`, and they can come in any order.
 */
class LyricsCode {
    private var id = ""
    private var parts = arrayOfNulls<String>(0)

    val count get() = parts.size
    val received get() = parts.count { it != null }
    fun has(index: Int) = parts.getOrNull(index) != null

    /** Null until all parts are here and fit together */
    var result: ScannedLyrics? = null
        private set

    /** @return true if [code] was new */
    fun add(code: String): Boolean {
        val (newId, number, of, part) = Format.matchEntire(code)?.destructured ?: return false
        val index = number.toInt() - 1
        val size = of.toInt()
        if (index !in 0 until size || part.length > MaxPart) return false
        if (newId != id || size != parts.size) {
            // Another song, or the same one after a change
            id = newId
            parts = arrayOfNulls(size)
            result = null
        }
        if (parts[index] != null) return false
        parts[index] = part
        if (received == size) {
            result = read(parts.joinToString(""))
            // Something was read wrongly: once more from the beginning
            if (result == null) parts = arrayOfNulls(size)
        }
        return true
    }

    private fun read(all: String): ScannedLyrics? {
        val bytes = fromBase45(all) ?: return null
        if ("%08X".format(java.util.Locale.ROOT, CRC32().apply { update(bytes) }.value) != id) return null
        val text = inflate(bytes) ?: return null
        val (title, artist, lyrics) = text.split('\n', limit = 3).takeIf { it.size == 3 } ?: return null
        return if (lyrics.isBlank()) null else ScannedLyrics(title, artist, lyrics)
    }

    private companion object {
        val Format = Regex("ORBL1:([0-9A-F]{8}):([0-9]{1,2})/([0-9]{1,2}):(.+)", RegexOption.DOT_MATCHES_ALL)
        const val Alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
        const val MaxPart = 4296

        /** More than any song has. A small code could otherwise grow without end. */
        const val MaxBytes = OwnLyrics.MaxLength * 4

        fun fromBase45(text: String): ByteArray? {
            if (text.length % 3 == 1) return null
            val out = ByteArrayOutputStream(text.length * 2 / 3)
            for (i in text.indices step 3) {
                val digits = text.substring(i, minOf(i + 3, text.length)).map { Alphabet.indexOf(it) }
                if (digits.any { it < 0 }) return null
                val value = digits[0] + digits[1] * 45 + (digits.getOrNull(2) ?: 0) * 2025
                if (digits.size == 3) {
                    if (value > 0xffff) return null
                    out.write(value shr 8)
                    out.write(value and 0xff)
                } else {
                    if (value > 0xff) return null
                    out.write(value)
                }
            }
            return out.toByteArray()
        }

        fun inflate(bytes: ByteArray): String? {
            val inflater = Inflater()
            return try {
                inflater.setInput(bytes)
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (!inflater.finished()) {
                    val size = inflater.inflate(buffer)
                    if (size == 0 || out.size() + size > MaxBytes) return null
                    out.write(buffer, 0, size)
                }
                out.toString("UTF-8")
            } catch (_: DataFormatException) {
                null
            } finally {
                inflater.end()
            }
        }
    }
}
