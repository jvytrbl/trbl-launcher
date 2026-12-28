package com.jvytrbl.lyrics.player

import android.content.res.Resources
import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
