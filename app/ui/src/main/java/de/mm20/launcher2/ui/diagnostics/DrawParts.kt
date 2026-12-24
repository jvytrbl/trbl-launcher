package de.mm20.launcher2.ui.diagnostics

import android.util.Log

/**
 * Parts of the home screen that can be left out from a computer, to measure what each of them costs:
 * `adb shell setprop log.tag.OrblNoGlass DEBUG`, then the launcher is started again. Nothing is left
 * out otherwise.
 */
internal object DrawParts {
    private fun isSet(name: String) = Log.isLoggable("Orbl$name", Log.DEBUG)

    /** Draws the wallpaper although the phone's own is the same picture */
    val ownWallpaper by lazy { isSet("OwnWallpaper") }
    val noGlass by lazy { isSet("NoGlass") }
    val noShadows by lazy { isSet("NoShadows") }
    val noPictures by lazy { isSet("NoPictures") }
    val noPages by lazy { isSet("NoPages") }
    val noPage1 by lazy { isSet("NoPage1") }
}
