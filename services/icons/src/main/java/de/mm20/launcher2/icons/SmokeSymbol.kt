package de.mm20.launcher2.icons

import android.util.LruCache

/**
 * An app with no one-colour icon gets a silhouette made from its normal icon, which fills the
 * whole circle. Only its front layer is kept, smaller, so it reads as a symbol like the others.
 */
internal fun smokeSymbol(icon: LauncherIcon): LauncherIcon {
    if (icon !is StaticLauncherIcon) return icon
    val fg = icon.foregroundLayer as? MonochromeIconLayer ?: return icon
    // The same object for the same icon: it holds the drawn picture, which would otherwise be
    // drawn again each time a page is shown
    fallbacks[icon]?.let { return it }
    return StaticLauncherIcon(
        foregroundLayer = fg.copy(scale = fg.scale * 0.62f),
        backgroundLayer = ColorLayer(0),
    ).also { fallbacks.put(icon, it) }
}

private val fallbacks = LruCache<LauncherIcon, LauncherIcon>(150)
