package de.mm20.launcher2.ui.launcher.homepages

import de.mm20.launcher2.ui.glass.GlassStyle
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.layout.requiredSize
import de.mm20.launcher2.ui.diagnostics.DrawParts
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.badges.Badge
import de.mm20.launcher2.icons.ColorLayer
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.icons.MonochromeIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the home pages, dock and folders show smoke mono icons, or the apps' own colours */
object HomeIconStyle {
    private const val PREFS = "home_pages"
    private const val KEY = "smoke_icons"
    private val _smoke = MutableStateFlow(true)
    val smoke: StateFlow<Boolean> = _smoke
    private const val WIDGETS_KEY = "smoke_widgets"
    private val _smokeWidgets = MutableStateFlow(true)

    /** Whether other apps' widgets get smoky colours, and glass behind their cards */
    val smokeWidgets: StateFlow<Boolean> = _smokeWidgets
    private var context: Context? = null

    fun setWidgets(context: Context, smoke: Boolean) {
        init(context)
        _smokeWidgets.value = smoke
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(WIDGETS_KEY, smoke) }
    }

    fun init(context: Context) {
        if (this.context != null) return
        this.context = context.applicationContext
        _smoke.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
        _smokeWidgets.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(WIDGETS_KEY, true)
    }

    fun set(context: Context, smoke: Boolean) {
        init(context)
        _smoke.value = smoke
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY, smoke) }
    }
}

/** Smoke mono: a dark smoky circle with a fine light rim and a soft shadow */
private val SmokeCircle = Color(0xD6060609)
private val SmokeRim = Color.White.copy(alpha = 0.24f)
private val SmokeSymbol = Pair(Color.White, Color.Transparent)
private val SmokeBadge = Pair(Color.White, Color.Black)

/**
 * An icon on the home pages. In smoke mono, the app's one-colour symbol in white on a dark
 * circle; [bare] leaves out the circle, for the small icons inside a folder.
 */
@Composable
internal fun HomeIcon(
    icon: () -> LauncherIcon?,
    size: Dp,
    modifier: Modifier = Modifier,
    badge: () -> Badge? = { null },
    bare: Boolean = false,
) {
    val smoke by HomeIconStyle.smoke.collectAsStateWithLifecycle()
    if (!smoke) {
        ShapedLauncherIcon(modifier = modifier, size = size, icon = icon, badge = badge)
        return
    }
    if (bare) {
        ShapedLauncherIcon(modifier = modifier, size = size, icon = icon, shape = CircleShape, themeColors = SmokeSymbol)
        return
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
      // A little larger, for the shadow
      Box(Modifier.requiredSize(size + 14.dp).asPicture(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                // Painted, as Android calculates a real shadow again for every icon and frame
                .drawBehind {
                    if (DrawParts.noShadows) return@drawBehind
                    val radius = this.size.minDimension / 2 + 5.dp.toPx()
                    val middle = center.copy(y = center.y + 1.5.dp.toPx())
                    drawCircle(
                        Brush.radialGradient(0.78f to Color.Black.copy(alpha = 0.34f), 1f to Color.Transparent, center = middle, radius = radius),
                        radius, middle,
                    )
                }
                .background(SmokeCircle, CircleShape)
                .border(1.dp, SmokeRim, CircleShape)
        )
        ShapedLauncherIcon(
            size = size, icon = icon, badge = badge, shape = CircleShape,
            themeColors = SmokeSymbol, badgeColors = SmokeBadge,
        )
      }
    }
}

/**
 * On slow phones, draws the element once and then moves it as a picture. For small things made of
 * several layers: a picture of a whole page takes such a phone longer than what is on it.
 */
internal fun Modifier.asPicture() = graphicsLayer {
    compositingStrategy = if (GlassStyle.isLight && !DrawParts.noPictures) CompositingStrategy.Offscreen
    else CompositingStrategy.Auto
}

/**
 * An app with no one-colour icon gets a silhouette made from its normal icon, which fills the
 * whole circle. Only its front layer is kept, smaller, so it reads as a symbol like the others.
 */
internal fun smokeFallback(icon: LauncherIcon): LauncherIcon {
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

private val fallbacks = android.util.LruCache<LauncherIcon, LauncherIcon>(150)
