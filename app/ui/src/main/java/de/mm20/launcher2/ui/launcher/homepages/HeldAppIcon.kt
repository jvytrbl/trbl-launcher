package de.mm20.launcher2.ui.launcher.homepages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.locals.LocalGridSettings
import kotlin.math.roundToInt

/**
 * The app that is dragged out of the app list. It is above the list and the pages, so that it stays
 * under the finger while the one makes way for the other.
 */
@Composable
internal fun BoxScope.HeldAppIcon() {
    val icon = HomeDragBus.icon ?: return
    val size = (LocalGridSettings.current.iconSize * 5 / 4).dp
    Box(
        Modifier
            .align(Alignment.TopStart)
            .offset {
                val half = size.toPx() / 2
                val at = HomeDragBus.position
                IntOffset((at.x - half).roundToInt(), (at.y - half * 1.6f).roundToInt())
            }
            .graphicsLayer {
                scaleX = 1.12f
                scaleY = 1.12f
                shadowElevation = 16.dp.toPx()
                shape = CircleShape
                clip = false
            }
    ) {
        ShapedLauncherIcon(size = size, icon = { icon })
    }
}
