package de.mm20.launcher2.ui.launcher.homepages

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Presses of the home button. From another app, it leads back to the page that was left. On the
 * launcher itself, it leads to the clock and widgets page.
 */
object HomeButtonEvents {
    class Press(val isFromApp: Boolean)

    private val _presses = MutableSharedFlow<Press>(extraBufferCapacity = 1)
    val presses: SharedFlow<Press> = _presses.asSharedFlow()

    fun press(isFromApp: Boolean = false) {
        _presses.tryEmit(Press(isFromApp))
    }

    /**
     * Whether something else was in front when home was pressed. Android tells a launcher that it was
     * covered only some time after an app has opened, so a short look into an app is recognized by the
     * lost focus. Pressed on the launcher itself, home pauses it only for a moment, which can also
     * happen without focus, as when a menu is open.
     */
    fun isFromApp(wasStopped: Boolean, hasFocus: Boolean, pausedFor: Long) =
        wasStopped || (!hasFocus && pausedFor > 300)
}
