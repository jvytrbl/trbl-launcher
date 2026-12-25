package de.mm20.launcher2.applications

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.drawable.AdaptiveIconDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import de.mm20.launcher2.icons.ColorLayer
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TintedIconLayer
import de.mm20.launcher2.icons.TransparentLayer
import de.mm20.launcher2.ktx.getSerialNumber
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.search.SearchableSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * A web page that a browser has added to the home screen. Android knows it only as a shortcut of the
 * browser; here it is an app like all the others.
 *
 * It keeps the key and the way it is saved of that shortcut (see LauncherShortcut), so that what is
 * already saved for it stays: being a favourite, its name, its icon.
 */
data class WebApp(
    private val shortcut: ShortcutInfo,
    /** Name of the browser */
    override val sourceName: String?,
    private val userSerialNumber: Long,
    override val labelOverride: String? = null,
    override val score: ResultScore = ResultScore.Unspecified,
) : Application {

    constructor(context: Context, shortcut: ShortcutInfo) : this(
        shortcut = shortcut,
        sourceName = try {
            val packageManager = context.packageManager
            packageManager.getApplicationInfo(shortcut.`package`, 0).loadLabel(packageManager).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        },
        userSerialNumber = shortcut.userHandle.getSerialNumber(context),
    )

    /** See LauncherApp */
    internal var cachedNormalizerResult: Pair<String, String>? = null

    override val isWebApp: Boolean get() = true
    override val domain: String = Domain

    /** Does not exist, so that the web app is not taken for the browser: its notifications are not from this page */
    override val componentName = ComponentName("web.${shortcut.`package`}", shortcut.id)
    internal val browserPackage: String get() = shortcut.`package`

    override val label: String
        get() = (shortcut.shortLabel ?: shortcut.longLabel ?: "").toString()
    override val user: UserHandle get() = shortcut.userHandle
    override val isSuspended: Boolean get() = false
    override val versionName: String? get() = null

    override val key: String
        get() = "$domain://${shortcut.`package`}/${shortcut.id}" +
                if (shortcut.userHandle == Process.myUserHandle()) "" else ":$userSerialNumber"

    /** The page can get a new icon */
    override val iconKey: String get() = "$key@${shortcut.lastChangedTimestamp}"

    override fun overrideLabel(label: String): WebApp = copy(labelOverride = label)

    override fun launch(context: Context, options: Bundle?): Boolean {
        try {
            context.getSystemService<LauncherApps>()!!.startShortcut(shortcut, null, options)
        } catch (e: ActivityNotFoundException) {
            Log.w("MM20", "Web app is gone", e)
            return false
        } catch (e: IllegalStateException) {
            // The phone is locked, for example. Nothing to forget the web app for.
            Log.w("MM20", "Web app cannot be opened now", e)
        } catch (e: SecurityException) {
            Log.w("MM20", "Only the default home app can open web apps", e)
        }
        return true
    }

    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? {
        val icon = withContext(Dispatchers.IO) {
            try {
                context.getSystemService<LauncherApps>()!!
                    .getShortcutIconDrawable(shortcut, DisplayMetrics.DENSITY_XXXHIGH)
            } catch (e: RuntimeException) {
                Log.w("MM20", "Icon of web app is not available", e)
                null
            }
        } ?: return null
        if (icon !is AdaptiveIconDrawable) {
            return StaticLauncherIcon(StaticIconLayer(icon = icon, scale = 1f), TransparentLayer)
        }
        val monochrome = if (themed && isAtLeastApiLevel(33)) icon.monochrome else null
        if (monochrome != null) {
            return StaticLauncherIcon(TintedIconLayer(scale = 1.5f, icon = monochrome), ColorLayer())
        }
        return StaticLauncherIcon(
            foregroundLayer = icon.foreground?.let { StaticIconLayer(icon = it, scale = 1.5f) } ?: TransparentLayer,
            backgroundLayer = icon.background?.let { StaticIconLayer(icon = it, scale = 1.5f) } ?: TransparentLayer,
        )
    }

    override val canUninstall: Boolean get() = true

    /** Asks first, as Android does for other apps */
    override fun uninstall(context: Context) {
        if (context !is Activity) return
        AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(context.getString(R.string.web_app_remove, labelOverride ?: label))
            .setMessage(context.getString(R.string.web_app_remove_message, sourceName ?: shortcut.`package`))
            .setPositiveButton(R.string.menu_remove) { _, _ -> remove(context) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    internal fun remove(context: Context) {
        val launcherApps = context.getSystemService<LauncherApps>()!!
        try {
            val pinned = getPinned(launcherApps, shortcut.`package`) ?: return
            launcherApps.pinShortcuts(
                shortcut.`package`,
                pinned.map { it.id }.filter { it != shortcut.id },
                shortcut.userHandle,
            )
            changes.tryEmit(Unit)
        } catch (e: RuntimeException) {
            Log.e("MM20", "Web app could not be removed", e)
        }
    }

    /** Those of the browser: a web app has none of its own */
    override fun openAppDetails(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", shortcut.`package`, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            Log.w("MM20", "No app details", e)
        }
    }

    override val canShareApk: Boolean get() = false

    override fun getSerializer(): SearchableSerializer = Serializer

    private object Serializer : SearchableSerializer {
        override fun serialize(searchable: SavableSearchable): String {
            searchable as WebApp
            return JSONObject()
                .put("packagename", searchable.shortcut.`package`)
                .put("id", searchable.shortcut.id)
                .put("user", searchable.userSerialNumber)
                .toString()
        }

        override val typePrefix: String get() = Domain
    }

    companion object {
        /** That of shortcuts */
        const val Domain = "shortcut"

        /** A web app was added or removed here */
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /**
         * Android tells only the default home app which web apps there are. While this is false, one that
         * is missing may still be there.
         */
        @Volatile
        var areKnown = false
            internal set

        /** Apps that open any web page */
        fun getBrowsers(context: Context): Set<String> {
            val intent = Intent(Intent.ACTION_VIEW, "https://example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
            return context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                // An app that opens only the pages of some site does not match example.com
                .mapTo(mutableSetOf()) { it.activityInfo.packageName }
        }

        /** A shortcut into the browser itself, such as a new tab, is no web app */
        fun isWebApp(shortcut: ShortcutInfo, browsers: Set<String>): Boolean =
            shortcut.`package` in browsers && !shortcut.isDeclaredInManifest && shortcut.isEnabled

        internal fun getPinned(launcherApps: LauncherApps, packageName: String? = null): List<ShortcutInfo>? =
            launcherApps.getShortcuts(
                LauncherApps.ShortcutQuery().setPackage(packageName)
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
                Process.myUserHandle(),
            )
    }
}
