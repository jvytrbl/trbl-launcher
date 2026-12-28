package com.jvytrbl.lyrics.music

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToLong

/** Better Lyrics has word times but fewer songs. LRCLIB has more songs, with line times. */
class LyricsRepository private constructor(context: Context) {

    private val own = OwnLyricsStore(File(context.filesDir, "own_lyrics"))
    private val _ownChanges = MutableStateFlow(0)
    val ownChanges: StateFlow<Int> = _ownChanges

    suspend fun getOwnLyrics(track: Track) = withContext(Dispatchers.IO) { own.read(track) }

    suspend fun setOwnLyrics(track: Track, text: String?) {
        withContext(Dispatchers.IO) { own.write(track, text) }
        _ownChanges.update { it + 1 }
    }

    private val cacheDir = File(context.cacheDir, "lyrics")
    private val mutex = Mutex()
    private enum class Format { Ttml, Lrc, Plain, None }
    private class Source(val format: Format, val text: String) {
        fun parse() = when (format) {
            Format.Ttml -> parseTtml(text)
            Format.Lrc -> parseLrc(text)
            Format.Plain -> parsePlainLyrics(text)
            Format.None -> null
        }
    }

    suspend fun getLyrics(track: Track): Lyrics? = withContext(Dispatchers.IO) {
        own.read(track)?.let { OwnLyrics.parse(it) }?.let { return@withContext it.copy(isOwn = true) }
        mutex.withLock {
            val file = File(cacheDir, cacheKey(track))
            val cached = readCache(file)
            val cachedLyrics = cached?.parse()
            val isFresh = System.currentTimeMillis() - file.lastModified() < CacheTime
            // Better lyrics can turn up later
            if (cached != null && (isFresh || cachedLyrics?.hasSyllables == true)) {
                return@withLock cachedLyrics
            }
            val source = try {
                load(track)
            } catch (e: IOException) {
                if (cached != null) return@withLock cachedLyrics
                throw e
            }
            writeCache(file, source)
            source.parse()
        }
    }

    private suspend fun load(track: Track): Source {
        var error: IOException? = null
        try {
            loadBetterLyrics(track)?.let { return it }
        } catch (e: IOException) {
            Log.w("OrblLyrics", "Better Lyrics is not available", e)
            error = e
        }
        loadLrcLib(track)?.let { return it }
        if (error != null) throw error
        return Source(Format.None, "")
    }

    private suspend fun loadBetterLyrics(track: Track): Source? {
        val title = track.title
        val artist = track.artist
        val shortTitle = title.withoutAdditions()
        val firstArtist = artist.firstArtist()
        // Only cached songs are available, and the exact spelling decides whether one is found
        val queries = listOf(
            Triple(title, artist, true),
            Triple(title, firstArtist, true),
            Triple(shortTitle, firstArtist, true),
            Triple(shortTitle, firstArtist, false),
        ).distinct()
        for ((song, singer, withAlbum) in queries) {
            val response = Http.get(
                "https://api.betterlyrics.org/getLyrics", "s" to song, "a" to singer,
                "al" to track.album.takeIf { withAlbum }, "d" to track.duration?.div(1000)?.toString().takeIf { withAlbum },
            )
            when (response.status) {
                200 -> {
                    val ttml = response.json().string("ttml") ?: continue
                    if (isOtherVersion(ttmlDuration(ttml), track.duration)) continue
                    if (parseTtml(ttml) != null) return Source(Format.Ttml, ttml)
                }

                401, 404, 422 -> continue
                else -> throw IOException("Better Lyrics: HTTP ${response.status}")
            }
        }
        return null
    }

    private suspend fun loadLrcLib(track: Track): Source? {
        val response = Http.get(
            "https://lrclib.net/api/search",
            "track_name" to track.title.withoutAdditions(), "artist_name" to track.artist.firstArtist(),
        )
        if (response.status == 404) return null
        if (response.status != 200) throw IOException("LRCLIB: HTTP ${response.status}")
        return chooseLrcLibResult(response.json(), track.duration)
            ?.let { (synced, text) -> Source(if (synced) Format.Lrc else Format.Plain, text) }
    }

    private fun Http.Response.json(): JsonElement = try {
        Json.parseToJsonElement(text)
    } catch (e: SerializationException) {
        throw IOException(e)
    }

    private fun readCache(file: File): Source? {
        val content = try {
            if (file.exists()) file.readText() else return null
        } catch (_: IOException) {
            return null
        }
        val format = Format.entries.find { it.name == content.substringBefore('\n') } ?: return null
        return Source(format, content.substringAfter('\n'))
    }

    private fun writeCache(file: File, source: Source) {
        try {
            cacheDir.mkdirs()
            file.writeText("${source.format.name}\n${source.text}")
            val files = cacheDir.listFiles() ?: return
            if (files.size > MaxCachedSongs) {
                files.sortedBy { it.lastModified() }
                    .take(files.size - MaxCachedSongs)
                    .forEach { it.delete() }
            }
        } catch (e: IOException) {
            Log.w("OrblLyrics", "Could not save lyrics", e)
        }
    }

    private fun cacheKey(track: Track): String {
        val key = listOf(track.title, track.artist, track.album, track.duration?.div(1000))
            .joinToString("\n").lowercase()
        return MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    companion object {
        @Volatile
        private var instance: LyricsRepository? = null

        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: LyricsRepository(context.applicationContext).also { instance = it }
        }

        private const val CacheTime = 7 * 24 * 60 * 60 * 1000L
        private const val MaxCachedSongs = 500
    }
}

private const val MaxDurationDifference = 4000L

private fun isOtherVersion(a: Long?, b: Long?) =
    a != null && b != null && abs(a - b) > MaxDurationDifference

private fun JsonElement.string(key: String): String? =
    ((this as? JsonObject)?.get(key))
        ?.let { it as? kotlinx.serialization.json.JsonPrimitive }
        ?.contentOrNull?.takeIf { it.isNotBlank() }

/** The synced lyrics with the closest duration, or else plain lyrics. True if they are synced. */
internal fun chooseLrcLibResult(results: JsonElement, duration: Long?): Pair<Boolean, String>? {
    val candidates = (results as? JsonArray).orEmpty().mapNotNull { result ->
        val resultDuration = (result as? JsonObject)?.get("duration")
            ?.jsonPrimitive?.doubleOrNull?.let { (it * 1000).roundToLong() }
        if (isOtherVersion(resultDuration, duration)) return@mapNotNull null
        val difference =
            if (resultDuration == null || duration == null) 0L else abs(resultDuration - duration)
        difference to result
    }.sortedBy { it.first }.map { it.second }
    candidates.firstNotNullOfOrNull { it.string("syncedLyrics")?.takeIf { lrc -> parseLrc(lrc) != null } }
        ?.let { return true to it }
    return candidates.firstNotNullOfOrNull { it.string("plainLyrics") }?.let { false to it }
}

private val Additions = Regex(
    """\s*[(\[](feat\.?|ft\.?|with|featuring)\s[^)\]]*[)\]]|\s+-\s+.*(remaster|version|edit|mono|stereo|live).*$|\s*[(\[][^)\]]*remaster[^)\]]*[)\]]""",
    RegexOption.IGNORE_CASE,
)

/** Removes guests and notes like "Remastered 2011" */
internal fun String.withoutAdditions(): String = replace(Additions, "").trim().ifEmpty { this }

internal fun String.firstArtist(): String = split(", ", "; ").first().trim().ifEmpty { this }
