package de.mm20.launcher2.ui.launcher.homepages

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import de.mm20.launcher2.applications.WebApp
import de.mm20.launcher2.preferences.ui.IconSettings
import androidx.core.net.toUri
import android.provider.Telephony
import android.provider.MediaStore
import android.content.pm.PackageManager
import android.content.Intent
import android.app.Activity
import android.content.Context
import androidx.compose.ui.unit.IntRect
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.edit
import de.mm20.launcher2.preferences.WidgetScreenTarget
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.WidgetRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.SearchService
import de.mm20.launcher2.searchable.PinnedLevel
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.searchable.VisibilityLevel
import de.mm20.launcher2.services.favorites.FavoritesService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import de.mm20.launcher2.notifications.NotificationRepository
import de.mm20.launcher2.ui.diagnostics.PerformanceMonitor
import android.appwidget.AppWidgetHost
import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.Widget
import java.util.UUID
import de.mm20.launcher2.preferences.ui.SearchUiSettings
import de.mm20.launcher2.preferences.ui.UiSettings

class HomePagesVM : ViewModel(), KoinComponent {
    private val searchService: SearchService by inject()
    private val searchableRepository: SavableSearchableRepository by inject()
    private val favoritesService: FavoritesService by inject()
    private val context: Context by inject()
    private val widgetRepository: WidgetRepository by inject()
    private val notificationRepository: NotificationRepository by inject()
    private val uiSettings: UiSettings by inject()
    private val iconSettings: IconSettings by inject()
    private val searchUiSettings: SearchUiSettings by inject()

    init {
        HomeLayoutStore.init(context)
        HomeIconStyle.init(context)
        if (HomeIconStyle.wasSmokeTurnedOff(context)) iconSettings.turnOffSmoke()
        removeFavoritesWidgetOnce()
        turnOffChargingAnimationOnce()
        keepKeyboardClosedOnce()
        viewModelScope.launch {
            notificationRepository.notifications.collect { PerformanceMonitor.onNotificationsChanged() }
        }
    }

    /**
     * The dock and the app pages show the favourite apps, so the favourites widget on the clock
     * page only repeats them. It is removed once; it can be added again from Edit widgets.
     */
    /** The charging animation redraws the home screen all the time while charging; it can be turned on again in Settings */
    private fun turnOffChargingAnimationOnce() {
        val preferences = context.getSharedPreferences("home_pages", Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_CHARGING_OFF, false)) return
        uiSettings.setChargingAnimation(false)
        preferences.edit { putBoolean(KEY_CHARGING_OFF, true) }
    }

    /** The app list opens without the keyboard, until the search bar is tapped; can be changed in Settings */
    private fun keepKeyboardClosedOnce() {
        val preferences = context.getSharedPreferences("home_pages", Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_KEYBOARD_CLOSED, false)) return
        searchUiSettings.setOpenKeyboard(false)
        preferences.edit { putBoolean(KEY_KEYBOARD_CLOSED, true) }
    }

    private fun removeFavoritesWidgetOnce() {
        val preferences = context.getSharedPreferences("home_pages", Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_FAVORITES_REMOVED, false)) return
        viewModelScope.launch {
            widgetRepository.get(parent = WidgetScreenTarget.Default.id).first()
                .filterIsInstance<AppsWidget>()
                .forEach { widgetRepository.delete(it) }
            preferences.edit { putBoolean(KEY_FAVORITES_REMOVED, true) }
        }
    }

    private val allApps = searchService.getAllApps()
        .map { it.standardProfileApps }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Installed apps of the personal profile, by key */
    val apps: StateFlow<Map<String, Application>> = allApps
        .map { list -> list.associateBy { it.key } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val layout: StateFlow<HomeLayout?> = HomeLayoutStore.layout

    init {
        viewModelScope.launch {
            combine(
                allApps,
                searchableRepository.getKeys(
                    maxVisibility = VisibilityLevel.SearchOnly,
                    includeTypes = listOf("app", "shortcut"),
                ),
                favoritesService.getFavorites(
                    includeTypes = listOf("app"),
                    minPinnedLevel = PinnedLevel.AutomaticallySorted,
                    limit = DockSize,
                ),
                HomeLayoutStore.layout,
            ) { apps, hidden, favorites, layout -> Triple(apps, hidden.toSet(), favorites) to (layout != null) }
                .collectLatest { (data, loaded) ->
                    val (apps, hidden, favorites) = data
                    // The app list is empty while it loads: syncing then would remove every app
                    if (!loaded || apps.isEmpty()) return@collectLatest
                    val installed = apps.map { it.key }.toSet() + if (WebApp.areKnown) emptySet() else {
                        // Not the default home app right now: they come back, and to the same place
                        HomeLayoutStore.layout.value?.known.orEmpty().filter { it.startsWith("${WebApp.Domain}://") }
                    }
                    // Hardly ever is so much uninstalled at once. More likely, Android does not know all apps yet.
                    val known = HomeLayoutStore.layout.value?.known.orEmpty()
                    if (known.size >= 8 && known.count { it in installed } < known.size / 2) delay(30_000)
                    val visible = apps.filter { it.key !in hidden }.map { it.key }
                    HomeLayoutStore.update { it.sync(installed, visible, favorites.map { f -> f.key }.ifEmpty { usualApps(apps) }) }
                }
        }
    }

    /** Phone, messages, browser, camera: for the dock of somebody who has no favourites yet */
    private fun usualApps(apps: List<Application>): List<String> {
        fun handler(intent: Intent) =
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return listOf(
            handler(Intent(Intent.ACTION_DIAL)),
            Telephony.Sms.getDefaultSmsPackage(context),
            handler(Intent(Intent.ACTION_VIEW, "https://example.com".toUri())),
            handler(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
        ).mapNotNull { name -> apps.firstOrNull { it.componentName.packageName == name }?.key }.distinct()
    }

    /** Opens [app], growing out of [bounds] */
    fun launch(app: Application, context: Context, bounds: IntRect?) {
        val view = (context as? Activity)?.window?.decorView
        val options = if (bounds != null && view != null) {
            ActivityOptionsCompat.makeScaleUpAnimation(view, bounds.left, bounds.top, bounds.width, bounds.height)
        } else {
            ActivityOptionsCompat.makeBasic()
        }
        if (app.launch(context, options.toBundle())) favoritesService.reportLaunch(app)
        else favoritesService.reset(app)
    }

    /** Widgets on the app pages, by id */
    val widgets: StateFlow<Map<String, Widget>> = widgetRepository.get(parent = HomePagesWidgetParent)
        .map { list -> list.associateBy { it.id.toString() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** Saves [widget] and puts it on app page [page], sized [w] × [h] cells */
    fun addWidget(widget: Widget, page: Int, w: Int, h: Int) {
        widgetRepository.create(widget, 0, HomePagesWidgetParent)
        HomeLayoutStore.update { it.addWidget(page, widget.id.toString(), w, h) }
    }

    fun updateWidget(widget: Widget) = widgetRepository.update(widget)

    fun removeWidget(id: String) {
        HomeLayoutStore.update { it.removeWidget(id) }
        val widget = widgets.value[id] ?: return
        if (widget is AppWidget) appWidgetHost?.deleteAppWidgetId(widget.config.widgetId)
        widgetRepository.delete(widget)
    }

    /** Set by the launcher activity, which hosts the app widgets */
    var appWidgetHost: AppWidgetHost? = null

    fun moveWidget(id: String, page: Int, x: Int, y: Int) = HomeLayoutStore.update { it.moveWidget(id, page, x, y) }
    fun resizeWidget(id: String, w: Int, h: Int) = HomeLayoutStore.update { it.resizeWidget(id, w, h) }

    fun move(from: HomeSlot, to: HomeSlot) = HomeLayoutStore.update { it.move(from, to) }
    fun place(key: String, to: HomeSlot) = HomeLayoutStore.update { it.place(HomeItem.App(key), to) }
    fun moveOutOfFolder(folder: HomeSlot, key: String, to: HomeSlot) =
        HomeLayoutStore.update { it.moveOutOfFolder(folder, key, to) }
    fun removeFromFolder(folder: HomeSlot, key: String) =
        HomeLayoutStore.update { it.removeFromFolder(folder, key) }
    fun reorderFolder(slot: HomeSlot, keys: List<String>) = HomeLayoutStore.update { it.reorderFolder(slot, keys) }
    fun renameFolder(slot: HomeSlot, name: String) = HomeLayoutStore.update { it.renameFolder(slot, name) }
    fun remove(slot: HomeSlot) = HomeLayoutStore.update { it.remove(slot) }
    fun addPage() = HomeLayoutStore.update { it.addPage() }
    fun removeEmptyPages() = HomeLayoutStore.update { it.withoutEmptyPages() }

    private companion object {
        const val KEY_FAVORITES_REMOVED = "favorites_widget_removed"
        const val KEY_CHARGING_OFF = "charging_animation_off"
        const val KEY_KEYBOARD_CLOSED = "keyboard_closed"

        /** Parent of the widgets on the app pages in the widget repository, apart from page 1's */
        val HomePagesWidgetParent: UUID = UUID.fromString("7a1b5e10-0000-4000-8000-00000000a9e5")
    }
}
