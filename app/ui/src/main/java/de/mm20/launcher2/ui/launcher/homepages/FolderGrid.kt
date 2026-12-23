package de.mm20.launcher2.ui.launcher.homepages

import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/** The apps of an open folder, which slide to their new places when [keys] change their order */
@Composable
internal fun FolderGrid(
    keys: List<String>,
    cellWidth: Dp,
    rowSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable (key: String) -> Unit,
) {
    // Column and row of each app
    val places = keys.mapIndexed { index, key ->
        key(key) {
            val target = Offset((index % HomeColumns).toFloat(), (index / HomeColumns).toFloat())
            val place = remember { Animatable(target, Offset.VectorConverter) }
            LaunchedEffect(target) { place.animateTo(target, spring(dampingRatio = 0.85f, stiffness = 500f)) }
            place
        }
    }
    Layout(
        content = { for (key in keys) key(key) { Box { content(key) } } },
        modifier = modifier,
    ) { measurables, _ ->
        val width = cellWidth.roundToPx()
        val placeables = measurables.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val pitch = height + rowSpacing.roundToPx()
        val rows = (keys.size + HomeColumns - 1) / HomeColumns
        layout(minOf(keys.size, HomeColumns) * width, (rows * pitch - rowSpacing.roundToPx()).coerceAtLeast(0)) {
            placeables.forEachIndexed { index, placeable ->
                val place = places[index].value
                placeable.place((place.x * width).roundToInt(), (place.y * pitch).roundToInt())
            }
        }
    }
}

/**
 * Which place in a folder's grid of [count] apps is at [position]. [grid] are the bounds of the
 * grid. Null outside of it and past the last app, unless [nearest]: then the closest place.
 */
internal fun folderIndexAt(grid: Rect, position: Offset, count: Int, nearest: Boolean = false): Int? {
    if (count == 0 || grid.isEmpty || !nearest && !grid.contains(position)) return null
    val columns = minOf(count, HomeColumns)
    val rows = (count + HomeColumns - 1) / HomeColumns
    val column = ((position.x - grid.left) / grid.width * columns).toInt().coerceIn(0, columns - 1)
    val row = ((position.y - grid.top) / grid.height * rows).toInt().coerceIn(0, rows - 1)
    val index = row * HomeColumns + column
    return if (nearest) index.coerceAtMost(count - 1) else index.takeIf { it < count }
}

/** The list with [key] moved to [index], the others keeping their order */
internal fun List<String>.withKeyAt(key: String, index: Int): List<String> {
    if (key !in this || indexOf(key) == index) return this
    val others = this - key
    val at = index.coerceIn(0, others.size)
    return others.take(at) + key + others.drop(at)
}
