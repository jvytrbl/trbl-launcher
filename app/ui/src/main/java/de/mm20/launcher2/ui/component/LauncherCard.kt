package de.mm20.launcher2.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.glass.LocalGlassWallpaper
import de.mm20.launcher2.ui.glass.glass
import de.mm20.launcher2.ui.locals.LocalDimWallpaper
import de.mm20.launcher2.ui.locals.LocalCardStyle
import de.mm20.launcher2.ui.theme.transparency.transparency

private val GlassCardShape = RoundedCornerShape(26.dp)

@Composable
fun LauncherCard(
    modifier: Modifier = Modifier,
    elevation: Dp = 2.dp,
    backgroundOpacity: Float = MaterialTheme.transparency.surface,
    shape: Shape = MaterialTheme.shapes.medium,
    color: Color = MaterialTheme.colorScheme.surface.copy(
        alpha = backgroundOpacity.coerceIn(
            0f,
            1f
        )
    ),
    glass: Boolean = false,
    glassAlpha: Float = 1f,
    content: @Composable () -> Unit = {}
) {
    val glassWallpaper = if (glass) LocalGlassWallpaper.current else null
    if (glassWallpaper != null) {
        Surface(
            modifier = modifier.glass(
                wallpaper = glassWallpaper,
                tint = MaterialTheme.colorScheme.surface,
                shape = GlassCardShape,
                dim = LocalDimWallpaper.current,
                alpha = glassAlpha,
            ),
            content = content,
            contentColor = MaterialTheme.colorScheme.onSurface,
            color = Color.Transparent,
        )
        return
    }
    Surface(
        modifier = modifier,
        shape = shape,
        content = content,
        contentColor = MaterialTheme.colorScheme.onSurface,
        color = color,
        shadowElevation = if (backgroundOpacity == 1f) elevation else 0.dp,
        tonalElevation = elevation,
    )
}