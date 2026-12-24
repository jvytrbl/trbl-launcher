package de.mm20.launcher2.ui.launcher.homepages

import de.mm20.launcher2.icons.LauncherIcon
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Carries a drag that starts in the app list over to the home pages. The app list's item starts it;
 * after that, the activity reports where the finger is, because the list closes and with it ends
 * the touch on its item. Positions are in window coordinates.
 */
object HomeDragBus {
    sealed interface Event {
        data class Start(val key: String, val position: Offset) : Event
        data class Move(val position: Offset, val time: Long) : Event
        data object Drop : Event
        data object Cancel : Event
    }

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 64)
    val events: SharedFlow<Event> = _events.asSharedFlow()

    /** True while a drag from the app list goes on */
    @Volatile
    var isActive = false
        private set

    /** The icon in the app list, which stays under the finger until it is let go */
    var icon by mutableStateOf<LauncherIcon?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
        private set

    fun start(key: String, icon: LauncherIcon?, position: Offset) {
        isActive = true
        this.icon = icon
        this.position = position
        _events.tryEmit(Event.Start(key, position))
    }

    fun move(position: Offset, time: Long) {
        if (!isActive) return
        this.position = position
        _events.tryEmit(Event.Move(position, time))
    }

    fun drop() {
        if (!isActive) return
        isActive = false
        icon = null
        _events.tryEmit(Event.Drop)
    }

    fun cancel() {
        if (!isActive) return
        isActive = false
        icon = null
        _events.tryEmit(Event.Cancel)
    }
}
