package de.mm20.launcher2.ui.glass

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.ui.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A wallpaper that is drawn by the launcher itself, so that cards can show a blurred version of
 * what is behind them. Android does not allow apps to read the system wallpaper.
 */
class GlassWallpaper(
    image: Bitmap,
    /** Downscaled and blurred copy of the picture. Computed once, because the wallpaper is static. */
    val blurred: Bitmap,
    /** Reads the picture again after [letGo] */
    private val source: (() -> Bitmap?)? = null,
) {
    /** As large as the screen. Null while it is not needed, because the phone shows the same one. */
    var image by mutableStateOf<Bitmap?>(image)
        private set

    /** Gives back the memory of the picture, if it can be read again */
    fun letGo() {
        if (source != null) image = null
    }

    suspend fun bringBack() {
        if (image == null) image = withContext(Dispatchers.IO) { source?.invoke() }
    }

    /** The picture, to calculate something from it */
    suspend fun read(): Bitmap? = (image ?: withContext(Dispatchers.IO) { source?.invoke() })?.let { readable(it) }
}

/** The scale and offset that make an image cover an area, like a center-cropped wallpaper. */
internal class CoverTransform(imageWidth: Int, imageHeight: Int, area: Size) {
    val scale = max(area.width / imageWidth, area.height / imageHeight)
    val offset = Offset(
        (area.width - imageWidth * scale) / 2f,
        (area.height - imageHeight * scale) / 2f,
    )
}

val LocalGlassWallpaper = compositionLocalOf<GlassWallpaper?> { null }

object GlassWallpaperStore {
    private const val FILE_NAME = "glass_wallpaper.jpg"

    /** Extra resolution, so that the picture stays sharp when it is zoomed in */
    private const val DECODE_SCALE = 1.5f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var loaded = false

    private val _wallpaper = MutableStateFlow<GlassWallpaper?>(null)
    val wallpaper: StateFlow<GlassWallpaper?> = _wallpaper.asStateFlow()

    private const val PREFS = "glass"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_WALLPAPER_ID = "wallpaper_id"

    private val _hasPicture = MutableStateFlow(false)

    /** Whether there is a saved picture, also while the glass is turned off */
    val hasPicture: StateFlow<Boolean> = _hasPicture.asStateFlow()

    private fun preferences(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Turns the glass on or off. The picture is kept, so that it can be turned on again.
     * Returns false if there is no picture to turn it on with.
     */
    suspend fun setEnabled(context: Context, enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = file(context)
            _hasPicture.value = file.exists()
            if (!enabled) {
                preferences(context).edit { putBoolean(KEY_ENABLED, false) }
                _wallpaper.value = null
                loaded = true
                return@withLock true
            }
            val image = (if (file.exists()) BitmapFactory.decodeFile(file.path) else null) ?: return@withLock false
            preferences(context).edit { putBoolean(KEY_ENABLED, true) }
            _wallpaper.value = create(image, file)
            loaded = true
            true
        }
    }

    /** Blurs the wallpaper again after the user has changed how much */
    suspend fun updateBlur(context: Context) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val current = _wallpaper.value ?: return@withLock
            val image = current.read() ?: return@withLock
            _wallpaper.value = create(image, file(context))
        }
    }

    /** Whether the phone's wallpaper is certainly not the saved picture any more */
    fun isOutdated(context: Context): Boolean {
        val saved = preferences(context).getInt(KEY_WALLPAPER_ID, 0)
        return saved > 0 && WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) != saved
    }

    /** Whether the phone's wallpaper is certainly the saved picture, which then need not be drawn over it */
    fun isPhoneWallpaper(context: Context): Boolean = try {
        val saved = preferences(context).getInt(KEY_WALLPAPER_ID, 0)
        saved > 0 && WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) == saved
    } catch (_: RuntimeException) {
        false
    }

    /** Loads the saved wallpaper, if there is one. Only does work on the first call. */
    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (loaded) return@withLock
            loaded = true
            GlassStyle.load(context)
            val file = file(context)
            _hasPicture.value = file.exists()
            if (!file.exists() || !preferences(context).getBoolean(KEY_ENABLED, true)) return@withLock
            val image = BitmapFactory.decodeFile(file.path)
            if (image == null) {
                Log.e("GlassWallpaper", "Saved wallpaper could not be decoded")
                return@withLock
            }
            _wallpaper.value = create(image, file)
        }
    }

    /**
     * Uses [image], which should have the size of the screen, as wallpaper of the launcher and of
     * the phone's home screen. The lock screen is not changed.
     * Returns false if it could not be saved. Setting the phone's wallpaper continues in the
     * background, because Android restarts activities when the wallpaper colors change.
     */
    /** When the launcher last set the phone's wallpaper, in the time base of SystemClock.elapsedRealtime */
    @Volatile
    var lastSetAt = 0L
        private set

    suspend fun set(context: Context, image: Bitmap): Boolean {
        val appContext = context.applicationContext
        lastSetAt = android.os.SystemClock.elapsedRealtime()
        if (!save(appContext, image)) return false
        scope.launch {
            try {
                val id = WallpaperManager.getInstance(appContext)
                    .setBitmap(image, null, true, WallpaperManager.FLAG_SYSTEM)
                preferences(appContext).edit { putInt(KEY_WALLPAPER_ID, id) }
            } catch (e: Exception) {
                Log.e("GlassWallpaper", "System wallpaper could not be set", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        R.string.wallpaper_crop_system_error,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
        return true
    }

    private suspend fun save(context: Context, image: Bitmap): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val file = file(context)
                val tempFile = File(file.path + ".tmp")
                try {
                    tempFile.outputStream().use {
                        if (!image.compress(Bitmap.CompressFormat.JPEG, 95, it)) {
                            throw IOException("Wallpaper could not be encoded")
                        }
                    }
                    if (!tempFile.renameTo(file)) throw IOException("Wallpaper could not be saved")
                    _wallpaper.value = create(image, file)
                    // Choosing a picture turns the glass on
                    preferences(context).edit { putBoolean(KEY_ENABLED, true).putInt(KEY_WALLPAPER_ID, 0) }
                    _hasPicture.value = true
                    loaded = true
                    true
                } catch (e: IOException) {
                    Log.e("GlassWallpaper", "Wallpaper could not be saved", e)
                    tempFile.delete()
                    false
                }
            }
        }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun create(image: Bitmap, file: File): GlassWallpaper {
        val density = Resources.getSystem().displayMetrics.density
        return GlassWallpaper(onGpu(image), blurForScreen(image, GlassStyle.blur * density)) {
            BitmapFactory.decodeFile(file.path)?.let(::onGpu)
        }
    }

    /** The same picture in the memory of the graphics chip only, instead of there and in the launcher's */
    private fun onGpu(image: Bitmap): Bitmap = try {
        image.copy(Bitmap.Config.HARDWARE, false) ?: image
    } catch (_: IllegalStateException) {
        image
    }

    /** Reads the picture at [uri], or returns null if that is not possible. */
    suspend fun decode(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            decodeOrThrow(context, uri)
        } catch (e: IOException) {
            Log.e("GlassWallpaper", "Picture could not be read", e)
            null
        } catch (e: SecurityException) {
            Log.e("GlassWallpaper", "Picture could not be read", e)
            null
        }
    }

    private fun decodeOrThrow(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        if (isAtLeastApiLevel(28)) {
            return ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(resolver, uri)
            ) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = coverScale(info.size.width, info.size.height) * DECODE_SCALE
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) throw IOException("Not a readable picture")
        val options = BitmapFactory.Options().apply {
            inSampleSize = (1f / (coverScale(bounds.outWidth, bounds.outHeight) * DECODE_SCALE)).toInt()
                .coerceAtLeast(1)
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Not a readable picture")
    }
}

/** Pictures in the memory of the graphics chip have to be copied from there to be read */
internal fun readable(image: Bitmap): Bitmap =
    if (image.config == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.ARGB_8888, false) else image

private fun coverScale(width: Int, height: Int): Float {
    val screen = Resources.getSystem().displayMetrics
    return max(screen.widthPixels.toFloat() / width, screen.heightPixels.toFloat() / height)
}

/**
 * Blurs [image] so that the blur has a standard deviation of [sigma] screen pixels once the image
 * is scaled to cover the screen.
 */
internal fun blurForScreen(image: Bitmap, sigma: Float): Bitmap {
    var small = image
    var imageSigma = sigma / coverScale(image.width, image.height)
    // Halving step by step averages all pixels. The blur hides the lower resolution.
    while (imageSigma > 6f && small.width > 16 && small.height > 16) {
        small = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
        imageSigma /= 2f
    }
    val width = small.width
    val height = small.height
    val pixels = IntArray(width * height)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    // Three box blurs are a close approximation of a gaussian blur
    val radius = ((imageSigma * 2f - 1f) / 2f).roundToInt().coerceAtLeast(1)
    val buffer = IntArray(pixels.size)
    repeat(3) {
        boxBlur(pixels, buffer, height, width, 1, width, radius)
        boxBlur(buffer, pixels, width, height, width, 1, radius)
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun boxBlur(
    source: IntArray,
    target: IntArray,
    lines: Int,
    length: Int,
    step: Int,
    lineStep: Int,
    radius: Int,
) {
    val window = radius * 2 + 1
    for (line in 0 until lines) {
        val start = line * lineStep
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val c = source[start + i.coerceIn(0, length - 1) * step]
            r += c shr 16 and 0xff
            g += c shr 8 and 0xff
            b += c and 0xff
        }
        for (i in 0 until length) {
            target[start + i * step] = 0xff shl 24 or
                    ((r + radius) / window shl 16) or
                    ((g + radius) / window shl 8) or
                    ((b + radius) / window)
            val added = source[start + (i + radius + 1).coerceAtMost(length - 1) * step]
            val removed = source[start + (i - radius).coerceAtLeast(0) * step]
            r += (added shr 16 and 0xff) - (removed shr 16 and 0xff)
            g += (added shr 8 and 0xff) - (removed shr 8 and 0xff)
            b += (added and 0xff) - (removed and 0xff)
        }
    }
}
