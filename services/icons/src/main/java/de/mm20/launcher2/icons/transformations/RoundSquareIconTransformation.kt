package de.mm20.launcher2.icons.transformations

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.core.graphics.drawable.toBitmap
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TransparentLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Old icons that are plain squares get the shape of all others. If their edge has one colour,
 * they become a little smaller on a plate of that colour, so that nothing in the corners is cut.
 */
internal class RoundSquareIconTransformation : LauncherIconTransformation {
    override suspend fun transform(icon: StaticLauncherIcon): StaticLauncherIcon {
        val picture = icon.foregroundLayer as? StaticIconLayer ?: return icon
        if (icon.backgroundLayer !is TransparentLayer || picture.scale != 1f) return icon
        val edge = withContext(Dispatchers.Default) {
            try {
                val size = 48
                val bitmap = picture.icon.toBitmap(size, size)
                IntArray(size * size).also { bitmap.getPixels(it, 0, size, 0, 0, size, size) }.let { edgeColor(it, size) }
            } catch (_: Exception) {
                null
            }
        } ?: return icon
        return StaticLauncherIcon(
            foregroundLayer = if (edge.plain) picture.copy(scale = 0.8f) else picture,
            // Any layer here makes the icon's shape apply
            backgroundLayer = StaticIconLayer(ColorDrawable(edge.color)),
        )
    }

    internal class Edge(val color: Int, val plain: Boolean)

    internal companion object {
        /** The colour along the edge of a square picture; null if it is not a filled square */
        fun edgeColor(pixels: IntArray, size: Int): Edge? {
            val edge = buildList {
                for (i in 1 until size - 1) {
                    add(pixels[size + i]); add(pixels[(size - 2) * size + i])
                    add(pixels[i * size + 1]); add(pixels[i * size + size - 2])
                }
            }
            if (edge.count { Color.alpha(it) > 230 } < edge.size * 0.97f) return null
            val color = edge.groupBy { it and 0xf0f0f0 }.values.maxBy { it.size }.let { near ->
                Color.rgb(near.sumOf { Color.red(it) } / near.size, near.sumOf { Color.green(it) } / near.size, near.sumOf { Color.blue(it) } / near.size)
            }
            val same = edge.count {
                abs(Color.red(it) - Color.red(color)) + abs(Color.green(it) - Color.green(color)) + abs(Color.blue(it) - Color.blue(color)) < 36
            }
            return Edge(color, same > edge.size * 0.8f)
        }
    }
}
