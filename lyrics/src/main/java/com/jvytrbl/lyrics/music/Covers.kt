package com.jvytrbl.lyrics.music

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.net.Uri
import android.util.Log
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/** Loads covers. Keeps none of them: whoever shows one holds it, and it is gone with them. */
internal object Covers {
    private const val MaxDownload = 5_000_000

    private val pictures = listOf(
        MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON,
    )
    private val links = listOf(
        MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
    )

    /** What tells one cover from another, without holding a picture */
    fun key(metadata: MediaMetadata): String {
        val attached = attached(metadata)
        val links = links.mapNotNull { key -> metadata.getString(key)?.takeIf { it.isNotBlank() } }
        // Without a link, covers of the same size only differ by their songs
        val name = links.ifEmpty { listOf(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM).map { metadata.getString(it) } }
        return name.joinToString("|") + "|${attached?.width}x${attached?.height}"
    }

    private fun attached(metadata: MediaMetadata): Bitmap? =
        pictures.mapNotNull { metadata.getBitmap(it) }.maxByOrNull { min(it.width, it.height) }

    /**
     * The sharpest cover that the player offers, as a square of at most [size] pixels. Players often
     * attach a small picture, for the notification, and a link to a larger one.
     */
    fun load(context: Context, metadata: MediaMetadata, size: Int): Bitmap? {
        val attached = attached(metadata)
        if (attached != null && min(attached.width, attached.height) >= size) return square(attached, size)
        val linked = links.firstNotNullOfOrNull { key ->
            metadata.getString(key)?.takeIf { it.isNotBlank() }?.let { read(context, Uri.parse(it), size) }
        }
        val best = listOfNotNull(attached, linked).maxByOrNull { min(it.width, it.height) } ?: return null
        return square(best, size)
    }

    private fun read(context: Context, uri: Uri, size: Int): Bitmap? = try {
        val bytes = when (uri.scheme) {
            "http", "https" -> Http.load(uri.toString().replaceFirst("http://", "https://"), MaxDownload).takeIf { it.status == 200 }?.bytes
            ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_FILE, ContentResolver.SCHEME_ANDROID_RESOURCE ->
                context.contentResolver.openInputStream(uri)?.use { input ->
                    input.readNBytesCompat(MaxDownload)
                }
            else -> null
        }
        bytes?.let { decode(it, size) }
    } catch (e: IOException) {
        Log.w("OrblLyrics", "Cover could not be loaded", e)
        null
    } catch (e: RuntimeException) {
        // Not allowed, or whatever goes wrong in the other app: a song without its cover is still a song
        Log.w("OrblLyrics", "Cover may not be read", e)
        null
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val size = read(buffer)
            if (size < 0) return out.toByteArray()
            if (out.size() + size > max) return null
            out.write(buffer, 0, size)
        }
    }

    /** Not larger than needed from the start: a cover can have 3000 × 3000 pixels */
    private fun decode(bytes: ByteArray, size: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        var sample = 1
        while (min(options.outWidth, options.outHeight) / (sample * 2) >= size) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** The middle of [picture], and always a copy: the player's own can be large, and is let go */
    private fun square(picture: Bitmap, size: Int): Bitmap {
        val readable = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
        val side = min(readable.width, readable.height)
        val target = max(1, min(side, size))
        val result = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
        val left = (readable.width - side) / 2
        val top = (readable.height - side) / 2
        android.graphics.Canvas(result).drawBitmap(
            readable, android.graphics.Rect(left, top, left + side, top + side),
            android.graphics.Rect(0, 0, target, target), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
        )
        return result
    }
}
