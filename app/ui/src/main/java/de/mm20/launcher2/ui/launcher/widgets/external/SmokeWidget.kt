package de.mm20.launcher2.ui.launcher.widgets.external

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.util.SparseIntArray
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.compositionLocalOf
import kotlin.math.roundToInt

/** Whether a widget stands alone on the wallpaper, so that smoke glass goes behind its card */
internal val LocalWidgetOnWallpaper = compositionLocalOf { false }

/** See-through black, for the cards of widgets. The glass behind them shows through. */
private val Card = Color.argb(0x52, 10, 10, 14)

/** A light veil, for panels on a card */
private val Panel = Color.argb(0x20, 255, 255, 255)

/** Dark text and symbols on light buttons stay solid */
private val Ink = Color.rgb(20, 20, 24)

/** Greys by the numbers of Android's palettes, 0 the lightest */
private fun grey(shade: Int): Int = when (shade) {
    in 0..100 -> Color.WHITE
    200 -> Color.rgb(228, 228, 234)
    300 -> Color.rgb(196, 196, 204)
    400 -> Color.rgb(166, 166, 174)
    500 -> Color.rgb(138, 138, 146)
    600 -> Color.rgb(92, 92, 100)
    else -> Ink
}

/** The colours that Android lets widgets take from the wallpaper, in smoke and white */
@RequiresApi(Build.VERSION_CODES.S)
internal fun smokeColorMapping(): SparseIntArray {
    val shades = listOf(0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000)
    fun ids(first: Int) = shades.indices.map { first + it }
    val mapping = SparseIntArray()
    // Text, symbols and buttons
    for (first in listOf(android.R.color.system_accent1_0, android.R.color.system_accent3_0)) {
        ids(first).forEachIndexed { i, id ->
            mapping.append(id, if (shades[i] == 700) Panel else grey(shades[i]))
        }
    }
    // Cards, panels and what is written on them
    for (first in listOf(
        android.R.color.system_neutral1_0, android.R.color.system_neutral2_0, android.R.color.system_accent2_0,
    )) {
        ids(first).forEachIndexed { i, id ->
            mapping.append(id, when (shades[i]) {
                700 -> Panel
                800, 900, 1000 -> Card
                else -> grey(shades[i])
            })
        }
    }
    return mapping
}

/**
 * Where [view] has drawn a see-through card, in its own pixels, or null if it has none: widgets
 * with colours or pictures of their own do not follow the ones they are given.
 */
internal fun findSmokeCard(view: View): Rect? {
    if (view.width < 24 || view.height < 24) return null
    val scale = (160f / minOf(view.width, view.height)).coerceAtMost(1f)
    val width = (view.width * scale).roundToInt()
    val height = (view.height * scale).roundToInt()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        view.draw(Canvas(bitmap).apply { scale(scale, scale) })
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        // A row or column belongs to the card if a good part of it is see-through
        fun seeThrough(i: Int) = Color.alpha(pixels[i]) in 40..225
        val rows = IntArray(height)
        val columns = IntArray(width)
        for (i in pixels.indices) if (seeThrough(i)) {
            rows[i / width]++
            columns[i % width]++
        }
        val top = rows.indexOfFirst { it > width / 4 }
        val bottom = rows.indexOfLast { it > width / 4 } + 1
        val left = columns.indexOfFirst { it > height / 4 }
        val right = columns.indexOfLast { it > height / 4 } + 1
        if (top < 0 || left < 0) return null
        val area = (bottom - top) * (right - left)
        if (area < width * height * 0.3f || rows.sum() < area * 0.3f) return null
        // To the edge if it is that close
        fun edge(value: Int, size: Int, full: Int) = when {
            value <= size * 0.02f -> 0
            value >= size * 0.98f -> full
            else -> (value / scale).roundToInt()
        }
        return Rect(
            edge(left, width, view.width), edge(top, height, view.height),
            edge(right, width, view.width), edge(bottom, height, view.height),
        )
    } catch (_: Exception) {
        // Some pictures cannot be drawn this way
        return null
    } finally {
        bitmap.recycle()
    }
}
