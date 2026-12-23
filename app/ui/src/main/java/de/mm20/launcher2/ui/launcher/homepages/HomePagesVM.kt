package de.mm20.launcher2.ui.launcher.homepages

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

class HomePagesVM : ViewModel(), KoinComponent {
    private val searchService: SearchService by inject()
    private val searchableRepository: SavableSearchableRepository by inject()
    private val favoritesService: FavoritesService by inject()
    private val context: Context by inject()
    private val widgetRepository: WidgetRepository by inject()
    private val notificationRepository: NotificationRepository by inject()

    init {
        HomeLayoutStore.init(context)
        removeFavoritesWidgetOnce()
        viewModelScope.launch {
            notificationRepository.notifications.collect { PerformanceMonitor.onNotificationsChanged() }
        }
    }

    /**
     * The dock and the app pages show the favourite apps, so the favourites widget on the clock
     * page only repeats them. It is removed once; it can be added again from Edit widgets.
     */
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
                    includeTypes = listOf("app"),
                ),
                favoritesService.getFavorites(
                    includeTypes = listOf("app"),
                    minPinnedLevel = PinnedLevel.AutomaticallySorted,
                    limit = DockSize,
                ),
                HomeLayoutStore.layout,
            ) { apps, hidden, favorites, layout -> Triple(apps, hidden.toSet(), favorites) to (layout != null) }
                .collect { (data, loaded) ->
                    val (apps, hidden, favorites) = data
                    // The app list is empty while it loads: syncing then would remove every app
                    if (!loaded || apps.isEmpty()) return@collect
                    val installed = apps.map { it.key }.toSet()
                    val visible = apps.filter { it.key !in hidden }.map { it.key }
                    HomeLayoutStore.update { it.sync(installed, visible, favorites.map { f -> f.key }) }
                }
        }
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

    fun move(from: HomeSlot, to: HomeSlot) = HomeLayoutStore.update { it.move(from, to) }
    fun place(key: String, to: HomeSlot) = HomeLayoutStore.update { it.place(HomeItem.App(key), to) }
    fun moveOutOfFolder(folder: HomeSlot, key: String, to: HomeSlot) =
        HomeLayoutStore.update { it.moveOutOfFolder(folder, key, to) }
    fun removeFromFolder(folder: HomeSlot, key: String) =
        HomeLayoutStore.update { it.removeFromFolder(folder, key) }
    fun renameFolder(slot: HomeSlot, name: String) = HomeLayoutStore.update { it.renameFolder(slot, name) }
    fun remove(slot: HomeSlot) = HomeLayoutStore.update { it.remove(slot) }
    fun addPage() = HomeLayoutStore.update { it.addPage() }
    fun removeEmptyPages() = HomeLayoutStore.update { it.withoutEmptyPages() }

    private companion object {
        const val KEY_FAVORITES_REMOVED = "favorites_widget_removed"
    }
}
