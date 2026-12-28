package com.jvytrbl.lyrics.player

import android.os.Build
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.MediaRouter2
import android.provider.Settings
import kotlinx.coroutines.delay

private const val SystemUiPackage = "com.android.systemui"
private const val ActionOutputDialog = "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"

/**
 * Opens Android's output switcher for [playerPackage]. There is no public API to do that for
 * another app, so if nothing shows up, the closest public alternative is opened.
 */
internal suspend fun showOutputSwitcher(activity: Activity, playerPackage: String?) {
    if ((Build.VERSION.SDK_INT >= 31) && playerPackage != null) {
        activity.sendBroadcast(
            Intent(ActionOutputDialog)
                .setPackage(SystemUiPackage)
                .putExtra("package_name", playerPackage)
        )
        // The dialog takes the focus when it opens
        repeat(30) {
            delay(100)
            if (!activity.hasWindowFocus()) return
        }
    }
    if ((Build.VERSION.SDK_INT >= 34) && MediaRouter2.getInstance(activity).showSystemOutputSwitcher()) {
        return
    }
    try {
        activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    } catch (_: ActivityNotFoundException) {
    }
}
