package de.mm20.launcher2.ui.glass

import kotlinx.coroutines.delay
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import android.util.Log
import android.graphics.Bitmap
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
    /** Whether the same picture is behind the launcher anyway. Then it is neither kept nor drawn again. */
    isBehind: Boolean = false,
) {
    val image = remember(wallpaper.image) { wallpaper.image?.asImageBitmap() }
    LaunchedEffect(wallpaper, isBehind) {
        if (isBehind) {
            // Not at once: it may only be on its way to another one
            delay(2000)
            wallpaper.letGo()
        } else wallpaper.bringBack()
    }
    val sigma = with(LocalDensity.current) { blurRadius.toPx() / 2f }
    val blurred by produceState<ImageBitmap?>(null, wallpaper, sigma) {
        value = if (sigma <= 0f) null else withContext(Dispatchers.Default) {
            wallpaper.read()?.let { blurForScreen(it, sigma).asImageBitmap() }
        }
    }
    // Slow phones get one that fits the screen, dot for dot: making a larger one smaller in each
    // frame takes the graphics chip long
    var screen by remember { mutableStateOf(IntSize.Zero) }
    val isLight = GlassStyle.isLight
    val fitting by produceState<ImageBitmap?>(null, wallpaper, screen, isLight, isBehind) {
        value = if (!isLight || isBehind || screen.width == 0 || screen.height == 0) null else withContext(Dispatchers.Default) {
            wallpaper.read()?.let { fit(it, screen).asImageBitmap() }
        }
    }
    LaunchedEffect(isBehind) { Log.i("GlassWallpaper", "The phone's wallpaper is the same picture: $isBehind") }
    Canvas(modifier.onSizeChanged { screen = it }) {
        val blur = blurred
        val fitted = fitting
        val progress = if (blur == null) 0f else blurProgress().coerceIn(0f, 1f)
        if (progress < 1f && !(isBehind && !DrawParts.ownWallpaper)) {
            if (fitted != null && fitted.width == size.width.toInt() && fitted.height == size.height.toInt()) {
                drawImage(fitted, filterQuality = FilterQuality.None)
            } else if (image != null) drawCover(image, 1f)
        }
        if (blur != null && progress > 0f) drawCover(blur, progress)
        if (dim) drawRect(Color.Black.copy(alpha = WallpaperDimAlpha))
    }
}

/** [image] as it covers a screen of [size], without anything see-through */
private fun fit(image: Bitmap, size: IntSize): Bitmap {
    val cover = CoverTransform(image.width, image.height, Size(size.width.toFloat(), size.height.toFloat()))
    val fitted = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(fitted).drawBitmap(
        image,
        android.graphics.Matrix().apply {
            setScale(cover.scale, cover.scale)
            postTranslate(cover.offset.x, cover.offset.y)
        },
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
    )
    fitted.setHasAlpha(false)
    return try {
        fitted.copy(Bitmap.Config.HARDWARE, false) ?: fitted
    } catch (_: IllegalStateException) {
        fitted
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
