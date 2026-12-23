package de.mm20.launcher2.icons.providers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TintedIconLayer
import de.mm20.launcher2.search.SavableSearchable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * An app's own one-colour icon, unless that is a plain area without any symbol, as browsers make
 * for web apps. Then the normal icon, to make a symbol from.
 */
internal class SystemSymbolProvider(private val context: Context) : IconProvider {
    override suspend fun getIcon(searchable: SavableSearchable, size: Int): LauncherIcon? {
        val icon = searchable.loadIcon(context, size, true)
        val layer = (icon as? StaticLauncherIcon)?.foregroundLayer as? TintedIconLayer ?: return icon
        val plain = withContext(Dispatchers.Default) { isPlain(layer.icon, layer.scale) }
        return if (plain) searchable.loadIcon(context, size, false) ?: icon else icon
    }

    internal companion object {
        /** Whether a round icon would be filled (almost) completely by [drawable], or not at all */
        fun isPlain(drawable: Drawable, scale: Float): Boolean {
            val size = 48
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            return try {
                val bounds = drawable.copyBounds()
                drawable.setBounds(0, 0, size, size)
                drawable.draw(Canvas(bitmap).apply { scale(scale, scale, size / 2f, size / 2f) })
                drawable.bounds = bounds
                val pixels = IntArray(size * size).also { bitmap.getPixels(it, 0, size, 0, 0, size, size) }
                var filled = 0
                var total = 0
                for (i in pixels.indices) {
                    val x = i % size - size / 2f + 0.5f
                    val y = i / size - size / 2f + 0.5f
                    if (x * x + y * y > size * size / 4f) continue
                    total++
                    if (Color.alpha(pixels[i]) > 128) filled++
                }
                filled > total * 0.9f || filled < total * 0.004f
            } catch (_: Exception) {
                false
            } finally {
                bitmap.recycle()
            }
        }
    }
}
