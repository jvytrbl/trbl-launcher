package de.mm20.launcher2.ui.launcher.widgets.external

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import de.mm20.launcher2.ui.base.WidgetHostView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import de.mm20.launcher2.ui.launcher.homepages.glassModifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.util.SparseIntArray
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.ScrollView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.iterator
import androidx.core.view.setPadding
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.ui.diagnostics.PerformanceMonitor
import de.mm20.launcher2.ui.base.LocalAppWidgetHost
import de.mm20.launcher2.ui.ktx.toPixels
import palettes.TonalPalette
import kotlin.math.roundToInt

@Composable
fun AppWidgetHost(
    widgetInfo: AppWidgetProviderInfo,
    widgetId: Int,
    modifier: Modifier = Modifier,
    borderless: Boolean = false,
    useThemeColors: Boolean = false,
    onLightBackground: Boolean = false,
    /** Smoky greys on glass instead of the widget's dark card */
    smoke: Boolean = false,
    /** Alone on the wallpaper. Without, it already lies on a glass card of the launcher */
    onWallpaper: Boolean = false,
) {
    val inset = if (borderless) 0.dp else 8.dp
    val padding = inset.toPixels().roundToInt()

    val colorScheme = MaterialTheme.colorScheme
    val appWidgetHost = LocalAppWidgetHost.current

    BoxWithConstraints(
        modifier = modifier,
    ) {
        val maxWidth = maxWidth
        val maxHeight = maxHeight
        key(widgetId) {
            var hostView by remember { mutableStateOf<View?>(null) }
            var card by remember { mutableStateOf(knownCards[widgetId]) }
            val showSmoke = smoke && isAtLeastApiLevel(33)
            LaunchedEffect(hostView, showSmoke, maxWidth, maxHeight) {
                val view = hostView
                if (!showSmoke || view == null) {
                    card = null
                    return@LaunchedEffect
                }
                if (card == null) {
                    // Smoke was just turned on, maybe again: at once, if the widget is known already
                    if (cardSizes[widgetId] == IntSize(view.width, view.height)) card = knownCards[widgetId]
                    misses.remove(widgetId)
                    lookedAt.remove(widgetId)
                }
                // Again after each update: some take the colour of the album cover, for example.
                // Widgets draw a moment later, and lists and pictures may take longer.
                // All widgets update when the launcher comes back on screen, mostly without a
                // change, so a small look comes first: a full one takes long enough to be felt.
                ((view as? WidgetHostView)?.updates ?: flowOf(0)).collectLatest {
                    delay(if (widgetId in knownCards) 700L else 400L)
                    val size = IntSize(view.width, view.height)
                    // With another size, its card is somewhere else
                    val isNew = widgetId !in knownCards || cardSizes[widgetId] != size
                    val known = knownCards[widgetId]
                    if (!isNew) delay(waitBeforeLook(known != null && !known.isWhole, misses[widgetId] ?: 0, lookedAt[widgetId] ?: 0L, SystemClock.elapsedRealtime()))
                    // Never while something moves under the finger
                    while (PerformanceMonitor.sinceTouch() < 600) delay(300)
                    if (!isNew && known != null && hasCard(view, known)) {
                        lookedAt[widgetId] = SystemClock.elapsedRealtime()
                        card = known
                        return@collectLatest
                    }
                    for (wait in listOf(0L, 2000L)) {
                        delay(wait)
                        while (PerformanceMonitor.sinceTouch() < 600) delay(300)
                        val found = findSmokeCard(view)
                        val isSame = found == known
                        card = found
                        knownCards[widgetId] = found
                        cardSizes[widgetId] = IntSize(view.width, view.height)
                        lookedAt[widgetId] = SystemClock.elapsedRealtime()
                        misses[widgetId] = if (found == null || found.isWhole) (misses[widgetId] ?: 0) + 1 else 0
                        // Only one that is just being filled needs a second look
                        if (isSame && !isNew) break
                    }
                }
            }
            val density = LocalDensity.current
            val corners = with(density) {
                if (!isAtLeastApiLevel(31)) 26.dp
                else LocalContext.current.resources
                    .getDimension(android.R.dimen.system_app_widget_background_radius)
                    .coerceIn(12.dp.toPx(), 32.dp.toPx()).toDp()
            }
            LaunchedEffect(hostView, card, showSmoke, corners, onWallpaper) {
                val found = card
                if (isAtLeastApiLevel(33)) {
                    val corner = with(density) { corners.toPx() }
                    hostView?.setRenderEffect(if (showSmoke && found != null) smokeEffect(
                        found, corner, veil = if (onWallpaper) 0.3f else 0f,
                    ) else null)
                }
            }
            card?.takeIf { showSmoke && onWallpaper && !it.isWhole }?.let { WidgetGlass(it, RoundedCornerShape(corners)) }
            AndroidView(
                modifier = modifier
                    .fillMaxSize(),
                factory = {
                    val view = appWidgetHost.createView(it.applicationContext, widgetId, widgetInfo)
                    enableNestedScroll(view)
                    hostView = view
                    return@AndroidView view
                },
                update = {
                    if (isAtLeastApiLevel(29)) {
                        it.setOnLightBackground(onLightBackground)
                    }
                    if (isAtLeastApiLevel(31)) {
                        if (useThemeColors) {
                            val colorMapping = getColorMapping(colorScheme)
                            it.setColorResources(colorMapping)
                        } else {
                            it.resetColorResources()
                        }
                        it.updateAppWidgetSize(
                            Bundle(),
                            arrayListOf(SizeF((maxWidth - inset * 2).value, (maxHeight - inset * 2).value))
                        )
                    } else {
                        it.updateAppWidgetSize(
                            null,
                            maxWidth.value.roundToInt(),
                            maxHeight.value.roundToInt(),
                            maxWidth.value.roundToInt(),
                            maxHeight.value.roundToInt(),
                        )
                        // Workaround to force update of the widget view
                        it.updateAppWidgetOptions(Bundle())
                    }
                    it.setPadding(padding)
                }
            )
        }
    }
}

/**
 * The smoky glass of the launcher behind [card], as on the dock, but without its border: it is larger
 * than the card and cut off in the shape of it.
 */
@Composable
private fun WidgetGlass(card: SmokeCard, corners: RoundedCornerShape) {
    val density = LocalDensity.current
    val bounds = card.bounds
    val outline = remember(card.outline) { card.outline?.mask?.asImageBitmap() }
    Box(
        Modifier
            .offset { IntOffset(bounds.left, bounds.top) }
            .size(with(density) { bounds.width().toDp() }, with(density) { bounds.height().toDp() })
            .then(
                if (outline == null) Modifier.clip(corners)
                else Modifier
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawImage(
                            outline, blendMode = BlendMode.DstIn, filterQuality = FilterQuality.High,
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        )
                    }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .requiredSize(
                    with(density) { bounds.width().toDp() } + GlassEdge * 2,
                    with(density) { bounds.height().toDp() } + GlassEdge * 2,
                )
                .then(glassModifier(RoundedCornerShape(0.dp)))
        )
    }
}

/** More than the bright edge of the glass, and where it bends what is behind it */
private val GlassEdge = 32.dp

/** Where the cards of the widgets were last found, so that the glass is there at once next time */
private val knownCards = mutableMapOf<Int, SmokeCard?>()

/** How large the widgets were then */
private val cardSizes = mutableMapOf<Int, IntSize>()

/** When each widget was last looked at */
private val lookedAt = mutableMapOf<Int, Long>()

/** How many times in a row a widget had no card */
private val misses = mutableMapOf<Int, Int>()

/**
 * How long to wait before a widget is looked at again. Widgets update each time the launcher comes
 * back, mostly without a change. A look takes long enough to be felt, so one with a card is looked at
 * every 10 s at most, and one without, such as a photo, less and less often.
 */
internal fun waitBeforeLook(hasCard: Boolean, misses: Int, lookedAt: Long, now: Long): Long {
    val pause = when {
        hasCard -> 10_000L
        misses <= 2 -> 60_000L
        misses <= 4 -> 10 * 60_000L
        else -> 60 * 60_000L
    }
    return (lookedAt + pause - now).coerceAtLeast(0L)
}

private fun enableNestedScroll(view: View) {
    if (view is ViewGroup) {
        for (child in view.iterator()) {
            enableNestedScroll(child)
        }
    }
    if (view is ListView || view is ScrollView) view.isNestedScrollingEnabled = true
}

@RequiresApi(Build.VERSION_CODES.S)
private fun getColorMapping(colorScheme: ColorScheme): SparseIntArray {
    val p = TonalPalette.fromInt(colorScheme.primary.toArgb())
    val s = TonalPalette.fromInt(colorScheme.secondary.toArgb())
    val t = TonalPalette.fromInt(colorScheme.tertiary.toArgb())
    val n = TonalPalette.fromInt(colorScheme.outline.toArgb())
    val nv = TonalPalette.fromInt(colorScheme.outlineVariant.toArgb())

    val colorResources = SparseIntArray()
    colorResources.append(android.R.color.system_accent1_0, p.tone(100))
    colorResources.append(android.R.color.system_accent1_10, p.tone(99))
    colorResources.append(android.R.color.system_accent1_50, p.tone(95))
    colorResources.append(android.R.color.system_accent1_100, p.tone(90))
    colorResources.append(android.R.color.system_accent1_200, p.tone(80))
    colorResources.append(android.R.color.system_accent1_300, p.tone(70))
    colorResources.append(android.R.color.system_accent1_400, p.tone(60))
    colorResources.append(android.R.color.system_accent1_500, p.tone(50))
    colorResources.append(android.R.color.system_accent1_600, p.tone(40))
    colorResources.append(android.R.color.system_accent1_700, p.tone(30))
    colorResources.append(android.R.color.system_accent1_800, p.tone(20))
    colorResources.append(android.R.color.system_accent1_900, p.tone(10))
    colorResources.append(android.R.color.system_accent1_1000, s.tone(0))
    colorResources.append(android.R.color.system_accent2_0, s.tone(100))
    colorResources.append(android.R.color.system_accent2_10, s.tone(99))
    colorResources.append(android.R.color.system_accent2_50, s.tone(95))
    colorResources.append(android.R.color.system_accent2_100, s.tone(90))
    colorResources.append(android.R.color.system_accent2_200, s.tone(80))
    colorResources.append(android.R.color.system_accent2_300, s.tone(70))
    colorResources.append(android.R.color.system_accent2_400, s.tone(60))
    colorResources.append(android.R.color.system_accent2_500, s.tone(50))
    colorResources.append(android.R.color.system_accent2_600, s.tone(40))
    colorResources.append(android.R.color.system_accent2_700, s.tone(30))
    colorResources.append(android.R.color.system_accent2_800, s.tone(20))
    colorResources.append(android.R.color.system_accent2_900, s.tone(10))
    colorResources.append(android.R.color.system_accent2_1000, t.tone(0))
    colorResources.append(android.R.color.system_accent3_0, t.tone(100))
    colorResources.append(android.R.color.system_accent3_10, t.tone(99))
    colorResources.append(android.R.color.system_accent3_50, t.tone(95))
    colorResources.append(android.R.color.system_accent3_100, t.tone(90))
    colorResources.append(android.R.color.system_accent3_200, t.tone(80))
    colorResources.append(android.R.color.system_accent3_300, t.tone(70))
    colorResources.append(android.R.color.system_accent3_400, t.tone(60))
    colorResources.append(android.R.color.system_accent3_500, t.tone(50))
    colorResources.append(android.R.color.system_accent3_600, t.tone(40))
    colorResources.append(android.R.color.system_accent3_700, t.tone(30))
    colorResources.append(android.R.color.system_accent3_800, t.tone(20))
    colorResources.append(android.R.color.system_accent3_900, t.tone(10))
    colorResources.append(android.R.color.system_accent3_1000, t.tone(0))
    colorResources.append(android.R.color.system_neutral1_0, n.tone(100))
    colorResources.append(android.R.color.system_neutral1_10, n.tone(99))
    colorResources.append(android.R.color.system_neutral1_50, n.tone(95))
    colorResources.append(android.R.color.system_neutral1_100, n.tone(90))
    colorResources.append(android.R.color.system_neutral1_200, n.tone(80))
    colorResources.append(android.R.color.system_neutral1_300, n.tone(70))
    colorResources.append(android.R.color.system_neutral1_400, n.tone(60))
    colorResources.append(android.R.color.system_neutral1_500, n.tone(50))
    colorResources.append(android.R.color.system_neutral1_600, n.tone(40))
    colorResources.append(android.R.color.system_neutral1_700, n.tone(30))
    colorResources.append(android.R.color.system_neutral1_800, n.tone(20))
    colorResources.append(android.R.color.system_neutral1_900, n.tone(10))
    colorResources.append(android.R.color.system_neutral1_1000, nv.tone(0))
    colorResources.append(android.R.color.system_neutral2_0, nv.tone(100))
    colorResources.append(android.R.color.system_neutral2_10, nv.tone(99))
    colorResources.append(android.R.color.system_neutral2_50, nv.tone(95))
    colorResources.append(android.R.color.system_neutral2_100, nv.tone(90))
    colorResources.append(android.R.color.system_neutral2_200, nv.tone(80))
    colorResources.append(android.R.color.system_neutral2_300, nv.tone(70))
    colorResources.append(android.R.color.system_neutral2_400, nv.tone(60))
    colorResources.append(android.R.color.system_neutral2_500, nv.tone(50))
    colorResources.append(android.R.color.system_neutral2_600, nv.tone(40))
    colorResources.append(android.R.color.system_neutral2_700, nv.tone(30))
    colorResources.append(android.R.color.system_neutral2_800, nv.tone(20))
    colorResources.append(android.R.color.system_neutral2_900, nv.tone(10))
    colorResources.append(android.R.color.system_neutral2_1000, nv.tone(0))

    return colorResources
}