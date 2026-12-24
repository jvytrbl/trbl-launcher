package de.mm20.launcher2.ui.launcher.homepages

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** An open folder growing out of its icon, and shrinking back into it */
@Stable
internal class FolderMotion {
    private val animatable = Animatable(0f)

    /** 0 for the icon, 1 for the open folder; a little more while it settles */
    val progress get() = animatable.value

    suspend fun open() {
        animatable.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 340f))
    }

    suspend fun close() {
        animatable.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
    }

    suspend fun snapToIcon() = animatable.snapTo(0f)
}

/** Corners like the folder icon's while small, and like the other glass panels' when large */
internal val FolderShape = RoundedCornerShape(object : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float =
        minOf(shapeSize.minDimension * 0.34f, with(density) { 34.dp.toPx() })
})

/**
 * Places an opening folder: [background] grows from [origin], the bounds of the folder's icon, to
 * the size of [content] in the middle of the screen. [icon] fades out over it first, then
 * [content] fades in, growing along.
 */
@Composable
internal fun FolderGrowLayout(
    progress: () -> Float,
    origin: () -> Rect?,
    background: @Composable () -> Unit,
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ime = WindowInsets.ime
    Layout(
        contents = listOf(background, icon, content),
        modifier = modifier,
    ) { (backgrounds, icons, contents), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val panel = contents.single().measure(
            Constraints(
                maxWidth = (width - 48.dp.roundToPx()).coerceAtLeast(0),
                maxHeight = (height - ime.getBottom(this)).coerceAtLeast(0),
            )
        )
        val target = Rect(
            Offset((width - panel.width) / 2f, (height - ime.getBottom(this) - panel.height) / 2f),
            Size(panel.width.toFloat(), panel.height.toFloat()),
        )
        // Without a known icon it grows a little in place
        val start = origin() ?: target.deflate(target.minDimension * 0.08f)
        val p = progress()
        val rect = lerp(start, target, p)
        val back = backgrounds.single().measure(
            Constraints.fixed(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1))
        )
        val front = icons.single().measure(Constraints())
        layout(width, height) {
            back.place(rect.left.roundToInt(), rect.top.roundToInt())
            val iconAlpha = (1f - p / 0.35f).coerceIn(0f, 1f)
            if (iconAlpha > 0f) {
                front.placeWithLayer(
                    (rect.center.x - front.width / 2f).roundToInt(),
                    (rect.center.y - front.height / 2f).roundToInt(),
                ) {
                    alpha = iconAlpha
                    // Never larger than the background
                    scaleX = minOf(rect.width / start.width, rect.height / start.height)
                    scaleY = scaleX
                }
            }
            panel.placeWithLayer(
                (rect.center.x - panel.width / 2f).roundToInt(),
                (rect.center.y - panel.height / 2f).roundToInt(),
            ) {
                alpha = ((p - 0.3f) / 0.5f).coerceIn(0f, 1f)
                // Drawn once and then only scaled as a picture: drawing every name and icon again at
                // each size is what makes frames slow. Sharp again once it stands still.
                compositingStrategy = if (p == 1f) CompositingStrategy.Auto else CompositingStrategy.Offscreen
                scaleX = rect.width / target.width
                scaleY = scaleX
            }
        }
    }
}
