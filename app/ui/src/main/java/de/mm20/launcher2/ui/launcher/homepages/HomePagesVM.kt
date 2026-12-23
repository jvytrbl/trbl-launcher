package de.mm20.launcher2.ui.launcher.homepages

import android.content.Context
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class HomePagesVM : ViewModel(), KoinComponent {
    private val searchService: SearchService by inject()
    private val searchableRepository: SavableSearchableRepository by inject()
    private val favoritesService: FavoritesService by inject()
    private val context: Context by inject()

    init {
        HomeLayoutStore.init(context)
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

    fun move(from: HomeSlot, to: HomeSlot) = HomeLayoutStore.update { it.move(from, to) }
    fun remove(slot: HomeSlot) = HomeLayoutStore.update { it.remove(slot) }
    fun addPage() = HomeLayoutStore.update { it.addPage() }
    fun removeEmptyPages() = HomeLayoutStore.update { it.withoutEmptyPages() }
}
