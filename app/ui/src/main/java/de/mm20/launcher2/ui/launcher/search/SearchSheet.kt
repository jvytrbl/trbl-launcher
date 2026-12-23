package de.mm20.launcher2.ui.launcher.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.glass.LocalGlassWallpaper
import de.mm20.launcher2.ui.glass.glass
import de.mm20.launcher2.ui.locals.LocalDimWallpaper
import de.mm20.launcher2.ui.theme.transparency.LocalTransparencyScheme
import de.mm20.launcher2.ui.theme.transparency.transparency

private val SheetCorners = 34.dp

/** The sheet is darker than the other glass, as many small names have to be read on it */
private const val SheetTint = 0.42f

/**
 * One sheet of smoky glass for the app list and the search results, with the search bar on it.
 * The cards in [content] become see-through. Without a glass wallpaper they stay as they are.
 */
@Composable
internal fun SearchSheet(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val wallpaper = LocalGlassWallpaper.current
    if (wallpaper == null) {
        Box(modifier, content = content)
        return
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val surface = MaterialTheme.colorScheme.surface
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = top)
                // Runs off the screen at the bottom, with its lower corners and edge
                .layout { measurable, constraints ->
                    val more = (SheetCorners + 4.dp).roundToPx()
                    val placeable = measurable.measure(
                        Constraints.fixed(constraints.maxWidth, constraints.maxHeight + more)
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                }
                // Drawn once and kept: only the list moves on it
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .glass(wallpaper = wallpaper, tint = surface, shape = RoundedCornerShape(SheetCorners), dim = LocalDimWallpaper.current)
                .background(surface.copy(alpha = SheetTint))
        )
        CompositionLocalProvider(
            LocalTransparencyScheme provides MaterialTheme.transparency.copy(surface = 0f, elevatedSurface = 0.55f),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    // Scrolls out under the upper edge of the sheet, softly
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val edge = top.toPx()
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent, 1f to Color.Black, startY = edge + 6.dp.toPx(), endY = edge + 34.dp.toPx(),
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                content = content,
            )
        }
    }
}
