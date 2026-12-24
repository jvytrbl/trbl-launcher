package de.mm20.launcher2.ui.glass

import de.mm20.launcher2.ui.diagnostics.DrawParts
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor

internal const val WallpaperDimAlpha = 0.3f

/**
 * Draws [wallpaper] so that it covers the whole area.
 * @param blurRadius blur of the entire wallpaper while a page is open, 0 to disable
 * @param blurProgress how far that blur is faded in, 0 to 1
 */
@Composable
fun GlassWallpaperLayer(
    wallpaper: GlassWallpaper,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 0.dp,
    blurProgress: () -> Float = { 0f },
    dim: Boolean = false,
    /** Whether the same picture is behind the launcher anyway. Slow phones do not draw it again. */
    isBehind: Boolean = false,
) {
    val image = remember(wallpaper) { wallpaper.image.asImageBitmap() }
    val sigma = with(LocalDensity.current) { blurRadius.toPx() / 2f }
    val blurred by produceState<ImageBitmap?>(null, wallpaper, sigma) {
        value = if (sigma <= 0f) null else withContext(Dispatchers.Default) {
            blurForScreen(readable(wallpaper.image), sigma).asImageBitmap()
        }
    }
    Canvas(modifier) {
        val blur = blurred
        val progress = if (blur == null) 0f else blurProgress().coerceIn(0f, 1f)
        if (progress < 1f && !(isBehind && GlassStyle.isLight && !DrawParts.ownWallpaper)) drawCover(image, 1f)
        if (blur != null && progress > 0f) drawCover(blur, progress)
        if (dim) drawRect(Color.Black.copy(alpha = WallpaperDimAlpha))
    }
}

private fun DrawScope.drawCover(image: ImageBitmap, alpha: Float) {
    val cover = CoverTransform(image.width, image.height, size)
    drawImage(
        image = image,
        dstOffset = IntOffset(floor(cover.offset.x).toInt(), floor(cover.offset.y).toInt()),
        dstSize = IntSize(
            ceil(image.width * cover.scale).toInt() + 1,
            ceil(image.height * cover.scale).toInt() + 1,
        ),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}
