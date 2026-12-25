package de.mm20.launcher2.ui.launcher.widgets.external

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.RequiresApi
import de.mm20.launcher2.ui.diagnostics.PerformanceMonitor
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Whether a widget stands alone on the wallpaper, without a glass card of the launcher */
internal val LocalWidgetOnWallpaper = compositionLocalOf { false }

/** A picture on a card, in the widget's pixels, with the radius of its corners */
internal data class SmokePicture(val bounds: Rect, val radius: Float)

/** The card of a widget: where it is, in the widget's pixels, its colour, and the pictures on it */
internal data class SmokeCard(
    val bounds: Rect,
    val color: Int,
    val pictures: List<SmokePicture> = emptyList(),
    /** The widget has no card of its own, such as a photo or plain text: this is all of it */
    val isWhole: Boolean = false,
    /** If the card is no rectangle, such as a round one */
    val outline: SmokeOutline? = null,
) {
    /** Dark and grey, as most widgets are in dark mode */
    val isDark get() = isDarkCard(color)
}

/** Where a widget has drawn something, small, to cut the glass behind it in the same shape */
internal class SmokeOutline(val mask: Bitmap, private val hash: Int) {
    override fun equals(other: Any?) = other is SmokeOutline && other.hash == hash
    override fun hashCode() = hash

    companion object {
        fun of(pixels: IntArray, width: Int, height: Int): SmokeOutline {
            // Soft shadows are not part of it
            val mask = IntArray(pixels.size) { ((Color.alpha(pixels[it]) - 96) * 4).coerceIn(0, 255) shl 24 }
            return SmokeOutline(Bitmap.createBitmap(mask, width, height, Bitmap.Config.ARGB_8888), mask.contentHashCode())
        }
    }
}

private const val MaxPictures = 8

/**
 * Turns a widget's card into smoke glass, whatever way its app sets the colours: the card becomes
 * see-through, panels on it a light veil, text and buttons white. On light and colourful cards,
 * that goes by how different something is from the card. Lively colours, such as those of calendar
 * events or team crests, stay as they are, and so do the pictures.
 */
private const val SmokeShader = """
uniform shader content;
uniform float3 card;
uniform float dark;
uniform float4 area;
uniform float corner;
uniform float veil;
uniform float flatness;
uniform float4 pictures[8];
uniform float radii[8];

float inside(float2 p, float4 r, float radius) {
    float2 q = abs(p - (r.xy + r.zw) * 0.5) - (r.zw - r.xy) * 0.5 + radius;
    return clamp(0.5 - (length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius), 0.0, 1.0);
}

half4 main(float2 p) {
    half4 c = content.eval(p);
    if (c.a < 0.004) return c;
    float3 rgb = c.rgb / c.a;
    float3 weights = float3(0.3, 0.59, 0.11);
    float light = dot(rgb, weights);
    float base = dot(card, weights);
    float v;
    float3 tone = rgb;
    if (dark > 0.5) {
        v = clamp((light - base) / (0.9 - base), 0.0, 1.0);
    } else {
        v = light > base ? (light - base) / max(1.0 - base, 0.3) : (base - light) / max(base, 0.3);
        v = clamp(v, 0.0, 1.0);
        // Without the card's own colour, which shines through soft edges
        tone = rgb - (card - base) * (1.0 - v);
    }
    float high = max(tone.r, max(tone.g, tone.b));
    float low = min(tone.r, min(tone.g, tone.b));
    float lively = smoothstep(0.2, 0.32, high - low);
    // Dark colours were made for a light card, and could not be read on smoke
    if (dark < 0.5) lively *= smoothstep(0.2, 0.38, light);
    // Shades that are hardly different from the card belong to it
    v = max(v - flatness, 0.0) / (1.0 - flatness);
    // Halfway tones a little lighter, so that lines and small text stay readable
    v = pow(v, 0.8);
    float4 smoke = float4(float3(v), v + (1.0 - v) * veil);
    float keep = lively;
    for (int i = 0; i < 8; i++) {
        if (radii[i] >= 0.0) keep = max(keep, inside(p, pictures[i], radii[i]));
    }
    float4 result = mix(smoke, float4(rgb, 1.0), keep) * c.a;
    // Square cards get the round corners of the glass
    if (p.x >= area.x && p.y >= area.y && p.x <= area.z && p.y <= area.w) result *= inside(p, area, corner);
    return half4(result);
}
"""

/**
 * @param corner radius of the card
 * @param veil how dark the card itself stays: some on its own glass, nothing on a card of the launcher
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun smokeEffect(card: SmokeCard, corner: Float, veil: Float = 0.3f): RenderEffect = RenderEffect.createRuntimeShaderEffect(
    RuntimeShader(SmokeShader).apply {
        setFloatUniform("card", Color.red(card.color) / 255f, Color.green(card.color) / 255f, Color.blue(card.color) / 255f)
        setFloatUniform("dark", if (card.isDark) 1f else 0f)
        val area = card.bounds
        setFloatUniform("area", area.left.toFloat(), area.top.toFloat(), area.right.toFloat(), area.bottom.toFloat())
        setFloatUniform("corner", corner)
        setFloatUniform("veil", veil)
        // On a card of the launcher, pale panels would look like a box in a box
        setFloatUniform("flatness", if (veil > 0f) 0.012f else 0.045f)
        val pictures = FloatArray(MaxPictures * 4)
        val radii = FloatArray(MaxPictures) { -1f }
        card.pictures.take(MaxPictures).forEachIndexed { i, it ->
            pictures[i * 4] = it.bounds.left.toFloat()
            pictures[i * 4 + 1] = it.bounds.top.toFloat()
            pictures[i * 4 + 2] = it.bounds.right.toFloat()
            pictures[i * 4 + 3] = it.bounds.bottom.toFloat()
            radii[i] = it.radius
        }
        setFloatUniform("pictures", pictures)
        setFloatUniform("radii", radii)
    }, "content",
)

/** Whether [view] still has [card], by a very small picture of it */
internal fun hasCard(view: View, card: SmokeCard): Boolean {
    if (view.width < 24 || view.height < 24 || card.isWhole) return false
    val scale = (40f / min(view.width, view.height)).coerceAtMost(1f)
    val width = (view.width * scale).roundToInt()
    val height = (view.height * scale).roundToInt()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return try {
        PerformanceMonitor.timed("Quick look") { view.draw(Canvas(bitmap).apply { scale(scale, scale) }) }
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var left = width
        var top = height
        var right = 0
        var bottom = 0
        var same = 0
        pixels.forEachIndexed { i, it ->
            val isCard = Color.alpha(it) > 200 && abs(Color.red(it) - Color.red(card.color)) < 5 &&
                    abs(Color.green(it) - Color.green(card.color)) < 5 && abs(Color.blue(it) - Color.blue(card.color)) < 5
            if (!isCard) return@forEachIndexed
            same++
            left = min(left, i % width)
            right = max(right, i % width + 1)
            top = min(top, i / width)
            bottom = max(bottom, i / width + 1)
        }
        // It must not have grown out of its place, as far as that can be seen in such a small
        // picture. A side that is not reached says nothing: a photo may cover it.
        val spare = 2.5f
        left >= card.bounds.left * scale - spare && top >= card.bounds.top * scale - spare &&
                right <= card.bounds.right * scale + spare && bottom <= card.bounds.bottom * scale + spare &&
                same > card.bounds.width() * scale * card.bounds.height() * scale * 0.1f
    } catch (_: Exception) {
        // Some pictures cannot be drawn this way
        true
    } finally {
        bitmap.recycle()
    }
}

/** Draws [view] small and looks for its card. Null only if there is nothing yet. */
internal suspend fun findSmokeCard(view: View): SmokeCard? {
    if (view.width < 24 || view.height < 24) return null
    val scale = (300f / min(view.width, view.height)).coerceAtMost(1f)
    val width = (view.width * scale).roundToInt()
    val height = (view.height * scale).roundToInt()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return try {
        PerformanceMonitor.timed("Close look") { view.draw(Canvas(bitmap).apply { scale(scale, scale) }) }
        val images = mutableListOf<Rect>()
        collectImages(view, view, images)
        images.forEach {
            it.set((it.left * scale).toInt(), (it.top * scale).toInt(), (it.right * scale).roundToInt(), (it.bottom * scale).roundToInt())
        }
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val card = withContext(Dispatchers.Default) {
            findSmokeCard(pixels, width, height, images) ?: wholeWidget(pixels, width, height, images)
        } ?: return null
        // To the edge if it is that close
        fun edge(value: Int, size: Int, full: Int) = when {
            value <= size * 0.02f -> 0
            value >= size * 0.98f -> full
            else -> (value / scale).roundToInt()
        }
        card.copy(
            bounds = Rect(
                edge(card.bounds.left, width, view.width), edge(card.bounds.top, height, view.height),
                edge(card.bounds.right, width, view.width), edge(card.bounds.bottom, height, view.height),
            ),
            pictures = card.pictures.map {
                val b = it.bounds
                SmokePicture(
                    Rect((b.left / scale).roundToInt(), (b.top / scale).roundToInt(), (b.right / scale).roundToInt(), (b.bottom / scale).roundToInt()),
                    it.radius / scale,
                )
            },
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Some pictures cannot be drawn this way
        null
    } finally {
        bitmap.recycle()
    }
}

private fun collectImages(root: View, view: View, into: MutableList<Rect>) {
    if (view.visibility != View.VISIBLE) return
    if (view is ImageView && view.drawable != null && view.width > 0 && view.height > 0) {
        val area = Rect(view.paddingLeft, view.paddingTop, view.width - view.paddingRight, view.height - view.paddingBottom)
        if (view !== root) (root as ViewGroup).offsetDescendantRectToMyCoords(view, area)
        if (area.intersect(0, 0, root.width, root.height)) into += area
    }
    if (view is ViewGroup) for (i in 0 until view.childCount) collectImages(root, view.getChildAt(i), into)
}

private fun brightness(c: Int) = (0.3f * Color.red(c) + 0.59f * Color.green(c) + 0.11f * Color.blue(c)) / 255f

private fun liveliness(c: Int) = (max(Color.red(c), max(Color.green(c), Color.blue(c))) -
        min(Color.red(c), min(Color.green(c), Color.blue(c)))) / 255f

/** Of a colour on a card, without the card's own colour that shines through soft edges */
private fun ownLiveliness(c: Int, card: Int): Float {
    val base = brightness(card)
    val light = brightness(c)
    val covered = (if (light > base) (light - base) / max(1f - base, 0.3f) else (base - light) / max(base, 0.3f)).coerceIn(0f, 1f)
    fun own(value: Int, of: Int) = value / 255f - (of / 255f - base) * (1f - covered)
    val r = own(Color.red(c), Color.red(card))
    val g = own(Color.green(c), Color.green(card))
    val b = own(Color.blue(c), Color.blue(card))
    return max(r, max(g, b)) - min(r, min(g, b))
}

private fun isDarkCard(c: Int) = brightness(c) <= 0.36f && liveliness(c) <= 0.2f

/**
 * A card is a large area in one or a few plain colours. If it is dark, the darkest of them is the
 * card itself, else the most common one. The others are panels on it.
 *
 * @param images where the widget shows images, to find those that are pictures and not symbols
 */
internal fun findSmokeCard(pixels: IntArray, width: Int, height: Int, images: List<Rect> = emptyList()): SmokeCard? {
    val rows = IntArray(height)
    val columns = IntArray(width)
    val colors = HashMap<Int, IntArray>()
    var solid = 0
    for (i in pixels.indices) {
        if (Color.alpha(pixels[i]) < 200) continue
        solid++
        rows[i / width]++
        columns[i % width]++
        colors.getOrPut(pixels[i] and 0xfefefe) { IntArray(1) }[0]++
    }
    if (solid < pixels.size * 0.3f) return null
    val plain = colors.filterValues { it[0] > solid * 0.05f }
    if (plain.values.sumOf { it[0] } < solid * 0.5f) return null
    val large = plain.filterValues { it[0] > solid * 0.1f }
    val main = large.maxByOrNull { it.value[0] }?.key ?: return null
    val card = if (isDarkCard(main)) large.keys.minBy { brightness(it) }.takeIf { isDarkCard(it) } ?: main else main
    val found = Rect(
        columns.indexOfFirst { it > height / 4 }, rows.indexOfFirst { it > width / 4 },
        columns.indexOfLast { it > height / 4 } + 1, rows.indexOfLast { it > width / 4 } + 1,
    ).takeIf { it.left >= 0 && it.top >= 0 && it.width() > 0 && it.height() > 0 } ?: return null
    // Round ones, and others that are no rectangle, have a good part outside of it. A box would cut
    // through them, so they keep their own shape.
    val outside = pixels.indices.count {
        Color.alpha(pixels[it]) > 128 && (it % width !in found.left until found.right || it / width !in found.top until found.bottom)
    }
    val isOdd = outside > solid * 0.004f
    val bounds = if (isOdd) Rect(0, 0, width, height) else found
    val pictures = images
        .filter { it.width().toLong() * it.height() < bounds.width().toLong() * bounds.height() * 0.6f }
        .mapNotNull { findPicture(pixels, width, height, it, plain.keys, card) }
        .distinct()
        .take(MaxPictures)
    return SmokeCard(
        bounds, card or (0xff shl 24), pictures,
        outline = if (isOdd) SmokeOutline.of(pixels, width, height) else null,
    )
}

/**
 * For a widget without a card. If it is (almost) all picture, it stays as it is. If it is text, rings
 * and the like on nothing, they become light, also if they were made for a light background.
 */
internal fun wholeWidget(pixels: IntArray, width: Int, height: Int, images: List<Rect>): SmokeCard? {
    var solid = 0
    var light = 0f
    val shades = HashMap<Int, Int>()
    for (c in pixels) {
        if (Color.alpha(c) < 128) continue
        solid++
        light += brightness(c)
        shades.merge(c and 0xf0f0f0, 1, Int::plus)
    }
    if (solid < pixels.size * 0.002f) return null
    val all = Rect(0, 0, width, height)
    // Photos have many shades; a few drawn shapes do not, however large they are
    val isPhoto = solid > pixels.size * 0.3f && shades.count { it.value > solid * 0.002f } > 40
    if (isPhoto) return SmokeCard(all, 0xff shl 24, listOf(SmokePicture(all, 0f)), isWhole = true)
    val card = if (light / solid < 0.4f) Color.WHITE else Color.BLACK
    val pictures = images.mapNotNull { findPicture(pixels, width, height, it, emptySet(), card) }.distinct().take(MaxPictures)
    return SmokeCard(all, card, pictures, isWhole = true)
}

/** Null if there is only a symbol in [image], which gets the colour of the text */
private fun findPicture(pixels: IntArray, width: Int, height: Int, image: Rect, plain: Set<Int>, card: Int): SmokePicture? {
    val area = Rect(image)
    if (!area.intersect(0, 0, width, height)) return null
    fun isPlain(x: Int, y: Int): Boolean {
        val c = pixels[y * width + x]
        return Color.alpha(c) < 200 || plain.any {
            abs(Color.red(c) - Color.red(it)) < 5 && abs(Color.green(c) - Color.green(it)) < 5 && abs(Color.blue(c) - Color.blue(it)) < 5
        }
    }
    // Without empty space around it
    while (area.height() > 0 && (area.left until area.right).all { isPlain(it, area.top) }) area.top++
    while (area.height() > 0 && (area.left until area.right).all { isPlain(it, area.bottom - 1) }) area.bottom--
    while (area.width() > 0 && (area.top until area.bottom).all { isPlain(area.left, it) }) area.left++
    while (area.width() > 0 && (area.top until area.bottom).all { isPlain(area.right - 1, it) }) area.right--
    if (area.width() < 12 || area.height() < 12) return null
    var other = 0
    var lively = 0
    val shades = HashMap<Int, Int>()
    val exact = HashMap<Int, Int>()
    for (y in area.top until area.bottom) for (x in area.left until area.right) {
        if (isPlain(x, y)) continue
        other++
        val c = pixels[y * width + x]
        if (ownLiveliness(c, card) > 0.35f) lively++
        shades.merge(c and 0xf0f0f0, 1, Int::plus)
        exact.merge(c and 0xfefefe, 1, Int::plus)
    }
    val size = area.width() * area.height()
    if (other < size * 0.6f) return null
    // Symbols are mostly of exactly one colour, with soft edges
    val symbol = exact.values.max() > other * 0.4f || shades.count { it.value > size * 0.015f } < 6
    if (lively < size * 0.25f && symbol) return null
    // Along the diagonal, a round corner of radius r starts after 0.293 r
    val half = min(area.width(), area.height()) / 2
    val empty = listOf(
        { i: Int -> isPlain(area.left + i, area.top + i) },
        { i: Int -> isPlain(area.right - 1 - i, area.top + i) },
        { i: Int -> isPlain(area.left + i, area.bottom - 1 - i) },
        { i: Int -> isPlain(area.right - 1 - i, area.bottom - 1 - i) },
    ).map { corner -> (0 until half).firstOrNull { !corner(it) } ?: 0 }.sorted()[2]
    val radius = if (empty == 0) 0f else ((empty + 0.5f) / 0.293f).coerceAtMost(half.toFloat())
    return SmokePicture(area, radius)
}
