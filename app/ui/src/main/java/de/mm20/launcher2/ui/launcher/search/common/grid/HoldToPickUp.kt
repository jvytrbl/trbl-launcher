package de.mm20.launcher2.ui.launcher.search.common.grid

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp

/** How far a held app has to be moved to leave the list. A finger that rests moves less than this. */
private val PickUpDistance = 8.dp

/**
 * Holding the element picks it up: [onHeld] is told at once, and [onPickUp] where the finger is in
 * the window as soon as it moves away. Letting go before that does nothing.
 */
@Composable
internal fun Modifier.holdToPickUp(
    key: Any,
    onHeld: (Boolean) -> Unit,
    onPickUp: (Offset) -> Unit,
): Modifier {
    val currentOnHeld by rememberUpdatedState(onHeld)
    val currentOnPickUp by rememberUpdatedState(onPickUp)
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        .onPlaced { placed[0] = it }
        .pointerInput(key) {
            // From where it was held, not the whole way: a resting finger trembles
            var moved = Offset.Zero
            var pickedUp = false
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    moved = Offset.Zero
                    pickedUp = false
                    currentOnHeld(true)
                },
                onDragEnd = { currentOnHeld(false) },
                onDragCancel = { currentOnHeld(false) },
                onDrag = { change, amount ->
                    change.consume()
                    moved += amount
                    if (pickedUp || moved.getDistance() < PickUpDistance.toPx()) return@detectDragGesturesAfterLongPress
                    val position = placed[0]?.takeIf { it.isAttached }?.localToWindow(change.position)
                        ?: return@detectDragGesturesAfterLongPress
                    // From here on, the activity follows the finger
                    pickedUp = true
                    currentOnPickUp(position)
                },
            )
        }
}
