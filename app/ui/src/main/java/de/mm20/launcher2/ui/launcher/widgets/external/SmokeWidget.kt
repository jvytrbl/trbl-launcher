package de.mm20.launcher2.ui.launcher.widgets.external

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Whether a widget stands alone on the wallpaper, so that smoke glass goes behind its card */
internal val LocalWidgetOnWallpaper = compositionLocalOf { false }

/** The card of a widget: where it is, in the widget's pixels, and how bright its colour is, 0 to 1 */
internal data class SmokeCard(val bounds: Rect, val brightness: Float)

/**
 * Turns a widget with a dark card into smoke glass, whatever way its app sets the colours: the
 * card becomes see-through, panels on it a light veil, text and buttons white. Lively colours,
 * such as those of calendar events or team crests, stay as they are.
 */
private const val SmokeShader = """
uniform shader content;
uniform float card;

half4 main(float2 p) {
    half4 c = content.eval(p);
    if (c.a < 0.004) return c;
    half3 rgb = c.rgb / c.a;
    half high = max(rgb.r, max(rgb.g, rgb.b));
    half low = min(rgb.r, min(rgb.g, rgb.b));
    half lively = smoothstep(0.2, 0.32, high - low);
    half light = dot(rgb, half3(0.3, 0.59, 0.11));
    half v = clamp((light - card) / (0.9 - card), 0.0, 1.0);
    // Halfway tones a little lighter, so that lines and small text stay readable
    v = pow(v, 0.8);
    half4 smoke = half4(half3(v), v + (1.0 - v) * 0.3);
    return mix(smoke, half4(rgb, 1.0), lively) * c.a;
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun smokeEffect(card: SmokeCard): RenderEffect = RenderEffect.createRuntimeShaderEffect(
    RuntimeShader(SmokeShader).apply { setFloatUniform("card", card.brightness) }, "content",
)

/** Draws [view] small and looks for its card, or null if it has none, like photos and plain text */
internal suspend fun findSmokeCard(view: View): SmokeCard? {
    if (view.width < 24 || view.height < 24) return null
    val scale = (200f / min(view.width, view.height)).coerceAtMost(1f)
    val width = (view.width * scale).roundToInt()
    val height = (view.height * scale).roundToInt()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return try {
        view.draw(Canvas(bitmap).apply { scale(scale, scale) })
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val card = withContext(Dispatchers.Default) { findSmokeCard(pixels, width, height) } ?: return null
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
            )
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

/**
 * A card is a large area in one or a few plain colours, dark and not lively. The darkest of them
 * is the card itself, the others are panels on it.
 */
internal fun findSmokeCard(pixels: IntArray, width: Int, height: Int): SmokeCard? {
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
    val large = plain.filterValues { it[0] > solid * 0.1f }.keys
    fun brightness(c: Int) = (0.3f * Color.red(c) + 0.59f * Color.green(c) + 0.11f * Color.blue(c)) / 255f
    fun liveliness(c: Int) = (max(Color.red(c), max(Color.green(c), Color.blue(c))) -
            min(Color.red(c), min(Color.green(c), Color.blue(c)))) / 255f
    val card = large.minByOrNull { brightness(it) } ?: return null
    if (brightness(card) > 0.36f || liveliness(card) > 0.2f) return null
    return SmokeCard(
        Rect(
            columns.indexOfFirst { it > height / 4 }, rows.indexOfFirst { it > width / 4 },
            columns.indexOfLast { it > height / 4 } + 1, rows.indexOfLast { it > width / 4 } + 1,
        ).takeIf { it.left >= 0 && it.top >= 0 && it.width() > 0 && it.height() > 0 } ?: return null,
        brightness(card),
    )
}
