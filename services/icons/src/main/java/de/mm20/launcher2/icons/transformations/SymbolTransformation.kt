package de.mm20.launcher2.icons.transformations

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import de.mm20.launcher2.icons.ColorLayer
import de.mm20.launcher2.icons.LauncherIconRenderSettings
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TintedIconLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Makes a one-colour symbol from the normal icon of an app that has none of its own: what stands
 * out from the icon's background colour becomes the symbol, whether it is light on dark, dark on
 * light or colourful. All symbols get about the same size. Icons without a clear background,
 * such as photos, are shown in greys instead, as a shape made from them would be a plain blob.
 */
internal class SymbolTransformation(private val resources: Resources) : LauncherIconTransformation {

    private val themed = ForceThemedIconTransformation()

    override suspend fun transform(icon: StaticLauncherIcon): StaticLauncherIcon {
        val background = icon.backgroundLayer
        // The app's own symbol, or a clock or text, which can be tinted as they are
        if (background is ColorLayer && background.color == 0) return icon
        if (icon.foregroundLayer !is StaticIconLayer) return themed.transform(icon)
        return withContext(Dispatchers.Default) {
            var picture = icon.render(LauncherIconRenderSettings(Size, Color.WHITE, Color.BLACK, 90, 10))
            val pixels = IntArray(Size * Size)
            picture.getPixels(pixels, 0, Size, 0, 0, Size, Size)
            var symbol = extractSymbol(pixels, Size)
            val back = background as? StaticIconLayer
            if (symbol != null && back != null && touchesEdge(pixels, Size)) {
                // Wider than icons usually are: some more of the picture, which icons leave out
                val wide = icon.copy(
                    foregroundLayer = icon.foregroundLayer.let { (it as StaticIconLayer).copy(scale = it.scale * 0.72f) },
                    backgroundLayer = back.copy(scale = back.scale * 0.72f),
                )
                picture = wide.render(LauncherIconRenderSettings(Size, Color.WHITE, Color.BLACK, 90, 10))
                val widePixels = IntArray(Size * Size)
                picture.getPixels(widePixels, 0, Size, 0, 0, Size, Size)
                symbol = extractSymbol(widePixels, Size) ?: symbol
            }
            if (symbol != null) {
                StaticLauncherIcon(
                    foregroundLayer = TintedIconLayer(BitmapDrawable(resources, symbol), scale = 1f),
                    backgroundLayer = ColorLayer(0),
                )
            } else {
                StaticLauncherIcon(
                    foregroundLayer = StaticIconLayer(BitmapDrawable(resources, inGreys(pixels, Size)), scale = 0.74f),
                    backgroundLayer = ColorLayer(0),
                )
            }
        }
    }

    internal companion object {
        const val Size = 192

        /** How much of the icon's width the symbol takes */
        private const val SymbolSize = 0.54f

        /** The symbol, white and as opaque as it stands out, or null if there is none */
        fun extractSymbol(pixels: IntArray, size: Int): Bitmap? {
            // Only the part that a round icon would show; the corners may hold other colours
            val radii = radii(size)
            var opaque = 0
            var total = 0
            var rimClear = 0
            var rimCount = 0
            val rim = IntArray(pixels.size)
            for (i in pixels.indices) {
                val alpha = Color.alpha(pixels[i])
                if (radii[i] < 0.97f) {
                    total++
                    if (alpha > 200) opaque++
                }
                if (radii[i] in 0.72f..0.95f) {
                    rim[rimCount++] = pixels[i]
                    if (alpha < 60) rimClear++
                }
            }
            if (opaque == 0) return null

            // A symbol without a background: the shape itself, unless it is a filled plate
            val clearRim = rimClear / rimCount.toFloat()
            val strengths = FloatArray(pixels.size)
            val backgroundColor = if (clearRim > 0.5f) dominant(pixels) else dominant(rim.copyOf(rimCount))
            // Nothing in the corners: then a logo may be wider than a round icon, and is kept whole
            var cornerCount = 0
            var cornerPlain = 0
            if (backgroundColor != null) for (i in pixels.indices) if (radii[i] > 1.12f) {
                cornerCount++
                if (Color.alpha(pixels[i]) < 60 || distance(pixels[i], backgroundColor) < 70f) cornerPlain++
            }
            val plainCorners = cornerPlain > cornerCount * 0.97f
            if (backgroundColor != null) {
                var strongest = 0f
                for (i in pixels.indices) {
                    if (clearRim <= 0.5f && radii[i] > 0.93f && !plainCorners) continue
                    val distance = distance(pixels[i], backgroundColor)
                    strengths[i] = distance * Color.alpha(pixels[i]) / 255f
                    strongest = max(strongest, strengths[i])
                }
                // Half as different as the most different part counts in full
                if (strongest > 40f) for (i in strengths.indices) {
                    val t = ((strengths[i] / strongest - 0.16f) / 0.34f).coerceIn(0f, 1f)
                    strengths[i] = t * t * (3 - 2 * t)
                } else strengths.fill(0f)
            }
            var covered = strengths.sum() / total
            if (covered !in 0.015f..0.62f) {
                // Several colours on nothing: their outline, if that is a shape and not a plate
                if (clearRim <= 0.5f) return null
                for (i in pixels.indices) strengths[i] = Color.alpha(pixels[i]) / 255f
                covered = strengths.sum() / total
                val bounds = bounds(strengths, size) ?: return null
                val filled = strengths.sum() / (bounds.width() * bounds.height())
                if (covered < 0.015f || filled > 0.72f) return null
            }
            val bounds = bounds(strengths, size) ?: return null

            // Cut out, and brought to the common size in the middle
            val cut = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
            cut.setPixels(IntArray(bounds.width() * bounds.height()) {
                val i = (bounds.top + it / bounds.width()) * size + bounds.left + it % bounds.width()
                Color.argb((strengths[i] * 255).roundToInt(), 255, 255, 255)
            }, 0, bounds.width(), 0, 0, bounds.width(), bounds.height())
            // Long and flat symbols, like names, may be a little wider
            val ratio = max(cut.width, cut.height) / min(cut.width, cut.height).toFloat()
            val target = size * SymbolSize * (1f + ((ratio - 1f) * 0.2f).coerceAtMost(0.3f))
            // Tiny symbols are not blown up until they are blurry
            val scale = (target / max(cut.width, cut.height)).coerceAtMost(2.4f)
            val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val w = cut.width * scale / 2
            val h = cut.height * scale / 2
            android.graphics.Canvas(result).drawBitmap(
                cut, null,
                android.graphics.RectF(size / 2f - w, size / 2f - h, size / 2f + w, size / 2f + h),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG),
            )
            cut.recycle()
            return result
        }

        private var radiiCache: FloatArray? = null

        /** Distance of each pixel from the middle, 1 at the edge of a round icon */
        private fun radii(size: Int): FloatArray {
            radiiCache?.let { if (it.size == size * size) return it }
            val center = (size - 1) / 2f
            return FloatArray(size * size) {
                val x = it % size - center
                val y = it / size - center
                sqrt(x * x + y * y) / (size / 2f)
            }.also { radiiCache = it }
        }

        /** Whether something other than the background reaches the left or right edge of the picture */
        fun touchesEdge(pixels: IntArray, size: Int): Boolean {
            val background = pixels[size / 2]
            return (size / 5 until size * 4 / 5).count { y ->
                distance(pixels[y * size + 1], background) > 90f || distance(pixels[y * size + size - 2], background) > 90f
            } > 3
        }

        /** The colour that most of [colors] have, more or less; null if there is no such colour */
        private fun dominant(colors: IntArray): Int? {
            val counts = IntArray(512)
            var visible = 0
            for (c in colors) if (Color.alpha(c) > 200) {
                counts[bucket(c)]++
                visible++
            }
            if (visible == 0) return null
            val largest = counts.indices.maxBy { counts[it] }
            var r = 0
            var g = 0
            var b = 0
            for (c in colors) if (Color.alpha(c) > 200 && bucket(c) == largest) {
                r += Color.red(c)
                g += Color.green(c)
                b += Color.blue(c)
            }
            val color = Color.rgb(r / counts[largest], g / counts[largest], b / counts[largest])
            // Gradients count too, as long as they stay near
            val near = colors.count { Color.alpha(it) > 200 && distance(it, color) < 70f }
            return color.takeIf { near > visible * 0.5f }
        }

        private fun bucket(c: Int) = (Color.red(c) shr 5 shl 6) or (Color.green(c) shr 5 shl 3) or (Color.blue(c) shr 5)

        private fun distance(a: Int, b: Int): Float {
            val r = Color.red(a) - Color.red(b)
            val g = Color.green(a) - Color.green(b)
            val bl = Color.blue(a) - Color.blue(b)
            return sqrt((r * r * 0.9f + g * g * 1.4f + bl * bl * 0.7f))
        }

        private fun bounds(strengths: FloatArray, size: Int): Rect? {
            val rect = Rect(size, size, 0, 0)
            for (i in strengths.indices) if (strengths[i] > 0.35f) {
                val x = i % size
                val y = i / size
                rect.set(min(rect.left, x), min(rect.top, y), max(rect.right, x + 1), max(rect.bottom, y + 1))
            }
            return rect.takeIf { it.width() > 3 && it.height() > 3 }
        }

        /** The icon in greys, cut to a circle */
        fun inGreys(pixels: IntArray, size: Int): Bitmap {
            val center = (size - 1) / 2f
            return Bitmap.createBitmap(IntArray(pixels.size) {
                val x = it % size - center
                val y = it / size - center
                val edge = (size / 2f - sqrt(x * x + y * y)).coerceIn(0f, 1f)
                val p = pixels[it]
                val grey = (0.3f * Color.red(p) + 0.59f * Color.green(p) + 0.11f * Color.blue(p)).roundToInt()
                Color.argb((Color.alpha(p) * edge).roundToInt(), grey, grey, grey)
            }, size, size, Bitmap.Config.ARGB_8888)
        }
    }
}
