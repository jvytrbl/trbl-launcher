package de.mm20.launcher2.ui.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp

/** Fades the content out at the upper edge: gone at [from], all there at [to] */
internal fun Modifier.fadeTop(from: Dp, to: Dp): Modifier = drawWithContent {
    drawFaded(from.toPx(), to.toPx(), 0f, to.toPx())
}

/** Fades the content out towards the lower edge, over [height] */
internal fun Modifier.fadeBottom(height: Dp): Modifier = drawWithContent {
    val fade = height.toPx().coerceAtMost(size.height)
    drawFaded(size.height, size.height - fade, size.height - fade, size.height)
}

private val LayerPaint = Paint()

/**
 * Only the strip from [top] to [bottom], where the content fades from [gone] to [there], goes
 * through a buffer. A buffer for all of the content would cost memory and time in every frame.
 */
private fun ContentDrawScope.drawFaded(gone: Float, there: Float, top: Float, bottom: Float) {
    if (bottom <= top) return drawContent()
    if (top > 0f) clipRect(bottom = top) { this@drawFaded.drawContent() }
    if (bottom < size.height) clipRect(top = bottom) { this@drawFaded.drawContent() }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(0f, top, size.width, bottom), LayerPaint)
        clipRect(top = top, bottom = bottom) {
            this@drawFaded.drawContent()
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = gone, endY = there),
                topLeft = androidx.compose.ui.geometry.Offset(0f, top),
                size = Size(size.width, bottom - top),
                blendMode = BlendMode.DstIn,
            )
        }
        canvas.restore()
    }
}
