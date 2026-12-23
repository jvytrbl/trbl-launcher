package de.mm20.launcher2.ui.launcher.sheets

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** The pictures of the widget picker, loaded in the background and no larger than they are shown */
internal object WidgetPictures {
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024 + 1
    }

    /** A few at a time, so that scrolling past many widgets does not keep all processors busy */
    private val slots = Semaphore(2)

    fun clear() = cache.evictAll()

    fun cached(key: String): ImageBitmap? = cache.get(key)

    suspend fun load(key: String, maxWidth: Int, maxHeight: Int, load: () -> Drawable?): ImageBitmap? {
        cached(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            slots.withPermit {
                try {
                    val drawable = load() ?: return@withPermit null
                    val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxWidth
                    val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxHeight
                    val scale = min(1f, min(maxWidth / width.toFloat(), maxHeight / height.toFloat()))
                    drawable.toBitmap(
                        (width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1),
                    ).asImageBitmap().also {
                        it.prepareToDraw()
                        cache.put(key, it)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The app is gone or its picture is broken
                    null
                }
            }
        }
    }
}

@Composable
internal fun rememberWidgetPicture(
    key: String, maxWidth: Int, maxHeight: Int, load: () -> Drawable?,
): State<ImageBitmap?> = produceState(WidgetPictures.cached(key), key) {
    if (value == null) value = WidgetPictures.load(key, maxWidth, maxHeight, load)
}

/** A widget with its texts, which would otherwise be read from its app each time it is drawn */
internal data class WidgetEntry(
    val info: AppWidgetProviderInfo,
    val label: String,
    val description: String?,
) {
    val key = "${info.provider.flattenToShortString()}/${info.profile.hashCode()}"
}

internal fun AppWidgetProviderInfo.toEntry(context: Context) = WidgetEntry(
    info = this,
    label = loadLabel(context.packageManager).orEmpty(),
    description = if (android.os.Build.VERSION.SDK_INT >= 31) try {
        loadDescription(context)?.toString()?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    } else null,
)
