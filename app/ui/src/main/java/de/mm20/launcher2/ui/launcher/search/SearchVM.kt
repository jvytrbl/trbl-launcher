package de.mm20.launcher2.ui.launcher.search

import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import de.mm20.launcher2.preferences.ui.SearchUiSettings
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.profiles.ProfileManager
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.search.SearchService
import de.mm20.launcher2.search.isUnspecified
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.searchable.VisibilityLevel
import de.mm20.launcher2.services.favorites.FavoritesService
import de.mm20.launcher2.ui.diagnostics.PerformanceMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** The app list, and the search in it. It searches apps only. */
class SearchVM : ViewModel(), KoinComponent {

    private val favoritesService: FavoritesService by inject()
    private val searchableRepository: SavableSearchableRepository by inject()
    private val permissionsManager: PermissionsManager by inject()
    private val profileManager: ProfileManager by inject()
    private val searchUiSettings: SearchUiSettings by inject()
    private val searchService: SearchService by inject()

    val launchOnEnter = searchUiSettings.launchOnEnter
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val searchQuery = mutableStateOf("")
    val isSearchEmpty = mutableStateOf(true)

    val profiles = profileManager.profiles
    val profileStates = profileManager.profileStates

    val hasProfilesPermission = permissionsManager.hasPermission(PermissionGroup.ManageProfiles)

    fun setProfileLock(profile: Profile?, locked: Boolean) {
        if (isAtLeastApiLevel(28) && profile != null) {
            if (locked) {
                profileManager.lockProfile(profile)
            } else {
                profileManager.unlockProfile(profile)
            }
        }
    }

    val appResults = mutableStateListOf<Application>()
    val workAppResults = mutableStateListOf<Application>()
    val privateSpaceAppResults = mutableStateListOf<Application>()

    val hiddenResultsButton = searchUiSettings.hiddenItemsButton
    val hiddenResults = mutableStateListOf<SavableSearchable>()

    val favoritesEnabled = searchUiSettings.favorites
    val hideFavorites = mutableStateOf(false)

    val allAppsEnabled = searchUiSettings.allApps

    /** The app that Enter opens */
    val bestMatch = mutableStateOf<Application?>(null)

    init {
        search("", forceRestart = true)
    }

    fun launchBestMatchOrAction(context: Context) {
        val app = bestMatch.value ?: return
        app.launch(context, null)
        favoritesService.reportLaunch(app)
    }

    fun reset() {
        search("")
    }

    /** Kept while the launcher is used, so that the database is not asked again for each letter typed */
    private val hiddenKeys = searchableRepository.getKeys(maxVisibility = VisibilityLevel.Hidden)
        .map { it.toSet() }
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    /** How much each app is used */
    private val weights = searchService.getAllApps()
        .flatMapLatest { all ->
            searchableRepository.getWeights(
                (all.standardProfileApps + all.workProfileApps + all.privateSpaceApps).map { it.key }.distinct()
            )
        }
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private var searchJob: Job? = null
    fun search(query: String, forceRestart: Boolean = false) {
        if (searchQuery.value == query && !forceRestart) return
        if (searchQuery.value != query) PerformanceMonitor.onKeystroke()
        searchQuery.value = query
        isSearchEmpty.value = query.isEmpty()
        hideFavorites.value = query.isNotEmpty()
        if (query.isEmpty()) bestMatch.value = null

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (query.isEmpty()) {
                val hiddenItemKeys = searchableRepository.getKeys(
                    maxVisibility = VisibilityLevel.SearchOnly,
                    includeTypes = listOf("app", "shortcut"),
                )
                val allApps = searchService.getAllApps()

                allApps
                    .combine(hiddenItemKeys) { results, hiddenKeys -> results to hiddenKeys }
                    .collectLatest { (results, hiddenKeys) ->
                        val hiddenItems = mutableListOf<SavableSearchable>()

                        val (hiddenApps, apps) = results.standardProfileApps.partition {
                            hiddenKeys.contains(
                                it.key
                            )
                        }
                        hiddenItems += hiddenApps

                        val (hiddenWorkApps, workApps) = results.workProfileApps.partition {
                            hiddenKeys.contains(
                                it.key
                            )
                        }
                        hiddenItems += hiddenWorkApps

                        val (hiddenPrivateApps, privateApps) = results.privateSpaceApps.partition {
                            hiddenKeys.contains(
                                it.key
                            )
                        }
                        hiddenItems += hiddenPrivateApps
                        appResults.updateItems(apps.distinctBy { it.key })
                        workAppResults.updateItems(workApps.distinctBy { it.key })
                        privateSpaceAppResults.updateItems(privateApps.distinctBy { it.key })
                        hiddenResults.updateItems(hiddenItems.distinctBy { it.key })
                    }

            } else {
                searchService.search(query)
                    .combine(hiddenKeys) { results, hidden ->
                        results.apps.orEmpty().filterNot { it.key in hidden }
                    }
                    // Skip results that are already outdated
                    .conflate()
                    .combine(launchOnEnter) { apps, onEnter -> apps.applyRanking(query) to onEnter }
                    .flowOn(Dispatchers.Default)
                    .collect { (apps, onEnter) ->
                        hiddenResults.updateItems(null)
                        workAppResults.updateItems(null)
                        privateSpaceAppResults.updateItems(null)
                        appResults.updateItems(apps)
                        PerformanceMonitor.onSearchResults()
                        bestMatch.value = if (onEnter) apps.firstOrNull() else null
                    }
            }
        }
    }

    private suspend fun <T : SavableSearchable> List<T>.applyRanking(query: String): List<T> {
        if (size <= 1) return this
        val weights = weights.first()
        return map { item ->
            val score = if (item.score.isUnspecified) {
                ResultScore.from(
                    query = query,
                    primaryFields = listOf(item.labelOverride ?: item.label),
                ).score
            } else {
                item.score.score
            }
            item to score * 0.6f + (weights[item.key] ?: 0.0).toFloat() * 0.4f
        }
            .sortedByDescending { (_, total) -> total }
            .map { (item, _) -> item }
            .distinctBy { it.key }
    }

    private fun <T> SnapshotStateList<T>.updateItems(newItems: List<T>?) {
        val items = newItems ?: emptyList()
        // Every change makes the whole list of results update
        if (this.toList() == items) return
        clear()
        addAll(items)
    }
}
