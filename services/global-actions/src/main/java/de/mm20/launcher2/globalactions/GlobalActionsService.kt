package de.mm20.launcher2.globalactions

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log

/** Opens Android's own panels. Works without any permission the user has to give. */
class GlobalActionsService(private val context: Context) {
    fun openNotificationDrawer() = expand("expandNotificationsPanel")

    fun openQuickSettings() = expand("expandSettingsPanel")

    @SuppressLint("WrongConstant")
    private fun expand(panel: String) {
        try {
            val statusBar = context.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod(panel).invoke(statusBar)
        } catch (e: ReflectiveOperationException) {
            Log.e("GlobalActions", "Panel could not be opened", e)
        } catch (e: SecurityException) {
            Log.e("GlobalActions", "Panel could not be opened", e)
        }
    }
}
