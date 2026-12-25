package de.mm20.launcher2.ui.launcher

import android.content.Intent
import android.os.Bundle
import de.mm20.launcher2.ui.diagnostics.FullRest
import com.android.launcher3.GestureNavContract
import de.mm20.launcher2.ui.launcher.scaffold.ScaffoldPage


class LauncherActivity: SharedLauncherActivity(LauncherActivityMode.Launcher) {
    override fun onCreate(savedInstanceState: Bundle?) {
        FullRest.watch(this)
        super.onCreate(savedInstanceState)
    }

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (requestCode >= 0) FullRest.isWaitingForResult = true
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val navContract = intent.let { GestureNavContract.fromIntent(it) }
        if (navContract != null) {
            val page = if (System.currentTimeMillis() - pauseTime > 5000L || pauseOnHome) {
                ScaffoldPage.Home
            } else {
                ScaffoldPage.Secondary
            }
            enterHomeTransitionManager.resolve(navContract, window, page)
        }
    }

    override fun onPause() {
        super.onPause()
        enterHomeTransitionManager.clear()
    }
}