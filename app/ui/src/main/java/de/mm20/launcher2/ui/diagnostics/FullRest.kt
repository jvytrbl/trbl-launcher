package de.mm20.launcher2.ui.diagnostics

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.content.edit
import de.mm20.launcher2.notifications.NotificationService
import de.mm20.launcher2.ui.launcher.LauncherActivity
import java.util.WeakHashMap

/**
 * Off unless turned on in the diagnostics: ends the launcher a few seconds after another app was
 * opened. Nothing of it is left then, so whatever still feels slow cannot come from it. Android
 * starts it again with the home button.
 */
internal object FullRest : Application.ActivityLifecycleCallbacks {
    private const val Prefs = "full_rest"
    private const val KeyEnabled = "enabled"
    private const val KeyUnbound = "unbound"
    private const val KeyCount = "count"
    const val Delay = 4000L

    private val handler = Handler(Looper.getMainLooper())
    private var application: Application? = null
    private val alive = WeakHashMap<Activity, Boolean>()

    /** Something was opened that gives an answer back, such as a file picker */
    var isWaitingForResult = false

    /** Replaced in tests */
    internal var end: () -> Unit = { Process.killProcess(Process.myPid()) }

    private fun preferences(context: Context) = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
    fun isEnabled(context: Context) = preferences(context).getBoolean(KeyEnabled, false)
    fun count(context: Context) = preferences(context).getInt(KeyCount, 0)
    fun setEnabled(context: Context, enabled: Boolean) =
        preferences(context).edit { putBoolean(KeyEnabled, enabled).putInt(KeyCount, 0) }

    /** To be called before the launcher's activity is created */
    fun watch(activity: Activity) {
        if (application != null) return
        application = activity.application.also { it.registerActivityLifecycleCallbacks(this) }
    }

    private fun listener(context: Context) = ComponentName(context, NotificationService::class.java)

    private val rest = Runnable {
        val app = application ?: return@Runnable
        if (!canRest(app)) return@Runnable
        // Android would start it again at once for the notifications
        preferences(app).edit(commit = true) { putBoolean(KeyUnbound, true).putInt(KeyCount, count(app) + 1) }
        try {
            NotificationListenerService.requestUnbind(listener(app))
        } catch (e: RuntimeException) {
            Log.w("FullRest", "Notifications could not be paused", e)
        }
        handler.postDelayed({ if (canRest(app)) end() else comeBack(app) }, 700)
    }

    internal fun canRest(context: Context): Boolean =
        isEnabled(context) && !isWaitingForResult && alive.isNotEmpty() &&
                // Settings, the player or an editor are open somewhere: nothing may be lost there
                alive.all { (activity, isStarted) -> activity is LauncherActivity && !isStarted } &&
                context.getSystemService(PowerManager::class.java).isInteractive

    private fun comeBack(context: Context) {
        if (!preferences(context).getBoolean(KeyUnbound, false)) return
        preferences(context).edit { putBoolean(KeyUnbound, false) }
        try {
            NotificationListenerService.requestRebind(listener(context))
        } catch (e: RuntimeException) {
            Log.w("FullRest", "Notifications could not be resumed", e)
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { alive[activity] = false }
    override fun onActivityStarted(activity: Activity) {
        alive[activity] = true
        handler.removeCallbacks(rest)
        comeBack(activity)
    }
    override fun onActivityResumed(activity: Activity) { if (activity is LauncherActivity) isWaitingForResult = false }
    override fun onActivityStopped(activity: Activity) {
        alive[activity] = false
        handler.removeCallbacks(rest)
        if (isEnabled(activity)) handler.postDelayed(rest, Delay)
    }
    override fun onActivityDestroyed(activity: Activity) { alive.remove(activity) }
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
}
