package de.mm20.launcher2.music

import android.content.Context
import de.mm20.launcher2.backup.Backupable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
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

interface LyricsRepository {
    /**
     * Null if there are no lyrics for this track.
     * @throws IOException if they could not be loaded
     */
    suspend fun getLyrics(track: Track): Lyrics?

    /** Changes whenever somebody has saved or removed their own lyrics */
    val ownChanges: StateFlow<Int>

    /** What somebody has added for this song. It goes before everything that is found online. */
    suspend fun getOwnLyrics(track: Track): String?

    /** @param text null to remove them */
    suspend fun setOwnLyrics(track: Track, text: String?)
}

/** Better Lyrics has word times but fewer songs. LRCLIB has more songs, with line times. */
internal class LyricsRepositoryImpl(context: Context) : LyricsRepository, Backupable {

    private val own = OwnLyricsStore(File(context.filesDir, "own_lyrics"))
    private val _ownChanges = MutableStateFlow(0)
    override val ownChanges: StateFlow<Int> = _ownChanges

    override suspend fun getOwnLyrics(track: Track) = withContext(Dispatchers.IO) { own.read(track) }

    override suspend fun setOwnLyrics(track: Track, text: String?) {
        withContext(Dispatchers.IO) { own.write(track, text) }
        _ownChanges.update { it + 1 }
    }

    override suspend fun backup(toDir: File) = withContext(Dispatchers.IO) { own.backup(toDir) }

    override suspend fun restore(fromDir: File) {
        withContext(Dispatchers.IO) { own.restore(fromDir) }
        _ownChanges.update { it + 1 }
    }

    private val cacheDir = File(context.cacheDir, "lyrics")
    private val mutex = Mutex()
    private val client by lazy {
        HttpClient {
            install(HttpTimeout) { requestTimeoutMillis = 12_000 }
        }
    }

    private enum class Format { Ttml, Lrc, Plain, None }
    private class Source(val format: Format, val text: String) {
        fun parse() = when (format) {
            Format.Ttml -> parseTtml(text)
            Format.Lrc -> parseLrc(text)
            Format.Plain -> parsePlainLyrics(text)
            Format.None -> null
        }
    }

    override suspend fun getLyrics(track: Track): Lyrics? = withContext(Dispatchers.IO) {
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
            Log.w("MM20", "Better Lyrics is not available", e)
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
            val response = client.get("https://api.betterlyrics.org/getLyrics") {
                header("User-Agent", UserAgent)
                parameter("s", song)
                parameter("a", singer)
                if (withAlbum) {
                    track.album?.let { parameter("al", it) }
                    track.duration?.let { parameter("d", it / 1000) }
                }
            }
            when (response.status.value) {
                200 -> {
                    val ttml = response.json().string("ttml") ?: continue
                    if (isOtherVersion(ttmlDuration(ttml), track.duration)) continue
                    if (parseTtml(ttml) != null) return Source(Format.Ttml, ttml)
                }

                401, 404, 422 -> continue
                else -> throw IOException("Better Lyrics: HTTP ${response.status.value}")
            }
        }
        return null
    }

    private suspend fun loadLrcLib(track: Track): Source? {
        val response = client.get("https://lrclib.net/api/search") {
            header("User-Agent", UserAgent)
            parameter("track_name", track.title.withoutAdditions())
            parameter("artist_name", track.artist.firstArtist())
        }
        if (response.status.value == 404) return null
        if (response.status.value != 200) throw IOException("LRCLIB: HTTP ${response.status.value}")
        return chooseLrcLibResult(response.json(), track.duration)
            ?.let { (synced, text) -> Source(if (synced) Format.Lrc else Format.Plain, text) }
    }

    private suspend fun HttpResponse.json(): JsonElement = try {
        Json.parseToJsonElement(bodyAsText())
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
            Log.w("MM20", "Could not save lyrics", e)
        }
    }

    private fun cacheKey(track: Track): String {
        val key = listOf(track.title, track.artist, track.album, track.duration?.div(1000))
            .joinToString("\n").lowercase()
        return MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val UserAgent = "LyricsClient/1.0 (Android)"
        const val CacheTime = 7 * 24 * 60 * 60 * 1000L
        const val MaxCachedSongs = 500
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
