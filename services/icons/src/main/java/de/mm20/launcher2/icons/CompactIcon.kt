package de.mm20.launcher2.icons

import android.content.res.Resources
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.ceil

/** Icons are drawn at up to this many pixels, whatever size was asked for first */
private const val MinIconPixels = 160

/**
 * The same icon without the pixels that are never seen: apps bring pictures of 432 × 432 pixels
 * for each layer, which would stay in memory for as long as the icon is shown or cached.
 */
internal fun LauncherIcon.compact(resources: Resources, size: Int): LauncherIcon {
    if (this !is StaticLauncherIcon) return this
    val foreground = foregroundLayer.compact(resources, size)
    val background = backgroundLayer.compact(resources, size)
    if (foreground === foregroundLayer && background === backgroundLayer) return this
    return StaticLauncherIcon(foregroundLayer = foreground, backgroundLayer = background)
}

private fun LauncherIconLayer.compact(resources: Resources, size: Int): LauncherIconLayer = when (this) {
    is StaticIconLayer -> icon.compact(resources, size, scale).let { if (it === icon) this else copy(icon = it) }
    is MonochromeIconLayer -> icon.compact(resources, size, scale).let { if (it === icon) this else copy(icon = it) }
    is TintedIconLayer -> icon.compact(resources, size, scale).let { if (it === icon) this else copy(icon = it) }
    else -> this
}

private fun Drawable.compact(resources: Resources, size: Int, scale: Float): Drawable {
    if (this::class != BitmapDrawable::class) return this
    val bitmap = (this as BitmapDrawable).bitmap ?: return this
    // The layer is drawn this large, of which the icon's shape shows a part
    val target = ceil(maxOf(size, MinIconPixels) * scale.coerceIn(0.5f, 2f)).toInt()
    // Only worth it, and only done, for square pictures that are clearly larger
    if (bitmap.width != bitmap.height || bitmap.width < target * 1.25f) return this
    return try {
        BitmapDrawable(resources, toBitmap(target, target))
    } catch (_: Exception) {
        this
    }
}
