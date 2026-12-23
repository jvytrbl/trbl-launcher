package de.mm20.launcher2.ui.launcher.homepages

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Presses of the home button, which bring the home pages back to the clock and widgets page */
object HomeButtonEvents {
    private val _presses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val presses: SharedFlow<Unit> = _presses.asSharedFlow()

    fun press() {
        _presses.tryEmit(Unit)
    }
}
