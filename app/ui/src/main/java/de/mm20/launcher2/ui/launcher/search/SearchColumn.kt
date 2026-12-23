package de.mm20.launcher2.ui.launcher.search

import kotlinx.coroutines.launch
import de.mm20.launcher2.ui.launcher.search.apps.LetterRail
import de.mm20.launcher2.ui.launcher.search.apps.shownLabel
import de.mm20.launcher2.ui.launcher.search.apps.letterRows
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.search.AppShortcut
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.Article
import de.mm20.launcher2.search.CalendarEvent
import de.mm20.launcher2.search.Contact
import de.mm20.launcher2.search.File
import de.mm20.launcher2.search.Location
import de.mm20.launcher2.search.Website
import de.mm20.launcher2.ui.component.LauncherCard
import de.mm20.launcher2.ui.launcher.search.apps.AppResults
import de.mm20.launcher2.ui.launcher.search.favorites.SearchFavorites
import de.mm20.launcher2.ui.launcher.search.favorites.SearchFavoritesVM
import de.mm20.launcher2.ui.launcher.sheets.HiddenItemsSheet
import de.mm20.launcher2.ui.launcher.sheets.LocalBottomSheetManager
import de.mm20.launcher2.ui.locals.LocalGridSettings
import de.mm20.launcher2.ui.theme.transparency.transparency
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.zip
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SearchColumn(
    modifier: Modifier = Modifier,
    paddingValues: PaddingValues = PaddingValues(0.dp),
    state: LazyListState = rememberLazyListState(),
    reverse: Boolean = false,
    userScrollEnabled: Boolean = true,
    onHideKeyboard: () -> Unit = {},
    isOpen: Boolean = true,
) {

    val columns = LocalGridSettings.current.columnCount
    val showList = LocalGridSettings.current.showList
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val viewModel: SearchVM = viewModel()

    val favoritesVM: SearchFavoritesVM = viewModel()
    val favorites by favoritesVM.favorites.collectAsStateWithLifecycle(emptyList())

    val hideFavs by viewModel.hideFavorites
    val favoritesEnabled by viewModel.favoritesEnabled.collectAsStateWithLifecycle(false)
    val allAppsEnabled by viewModel.allAppsEnabled.collectAsStateWithLifecycle(false)

    val apps = viewModel.appResults
    val workApps = viewModel.workAppResults
    val privateApps = viewModel.privateSpaceAppResults
    val profiles by viewModel.profiles.collectAsStateWithLifecycle(emptyList())
    val profileStates by viewModel.profileStates.collectAsStateWithLifecycle(emptyMap())

    val hiddenResults = viewModel.hiddenResults

    val bestMatch by viewModel.bestMatch

    val query by viewModel.searchQuery
    val isSearchEmpty by viewModel.isSearchEmpty

    val hasProfilesPermission by viewModel.hasProfilesPermission.collectAsStateWithLifecycle(false)

    val pinnedTags by favoritesVM.pinnedTags.collectAsStateWithLifecycle(emptyList())
    val selectedTag by favoritesVM.selectedTag.collectAsStateWithLifecycle(null)
    val compactTags by favoritesVM.compactTags.collectAsStateWithLifecycle(false)
    val favoritesEditButton by favoritesVM.showEditButton.collectAsStateWithLifecycle(false)
    val favoritesTagsExpanded by favoritesVM.tagsExpanded.collectAsStateWithLifecycle(false)

    var selectedAppProfileIndex by remember { mutableIntStateOf(-1) }
    var selectedAppIndex: Int by remember(query) { mutableIntStateOf(-1) }

    LaunchedEffect(profiles) {
        var previousState: Profile.State? = null
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.profileStates.map { it[Profile.Type.Private] }.collect {

                if (it == previousState) return@collect
                previousState = it

                viewModel.search("")

                if (it?.locked == false && !it.hidden) {
                    val index = profiles.indexOfFirst { p -> p.type == Profile.Type.Private }
                    if (index != -1) {
                        selectedAppProfileIndex = index
                    }
                }
            }
        }
    }

    // Without a search, the apps are grouped by their first letter
    val hasTabs = isSearchEmpty && profiles.size > 1 && allAppsEnabled
    val shownProfiles = profiles.filter { profileStates[it.type]?.hidden == false }
    val shownProfile = shownProfiles.getOrNull(selectedAppProfileIndex) ?: shownProfiles.firstOrNull()
    val byLetter = isSearchEmpty && allAppsEnabled && !showList && !reverse &&
            (!hasTabs || shownProfile == null || shownProfile.type == Profile.Type.Personal)
    val letterColumns = (columns - 1).coerceAtLeast(3)
    val appList = apps.toList()
    val letterRows = remember(appList, letterColumns, byLetter) {
        if (byLetter) letterRows(appList, letterColumns) { it.shownLabel } else emptyList()
    }
    val scope = rememberCoroutineScope()

    SearchSheet(modifier, isOpen = isOpen) {
                LazyColumn(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    state = state,
                    userScrollEnabled = userScrollEnabled,
                    contentPadding = paddingValues,
                    reverseLayout = reverse,
                ) {
                    if (!hideFavs && favoritesEnabled) {
                        SearchFavorites(
                            favorites = favorites,
                            selectedTag = selectedTag,
                            pinnedTags = pinnedTags,
                            tagsExpanded = favoritesTagsExpanded,
                            onSelectTag = { favoritesVM.selectTag(it) },
                            reverse = reverse,
                            onExpandTags = {
                                favoritesVM.setTagsExpanded(it)
                            },
                            compactTags = compactTags,
                            editButton = favoritesEditButton
                        )
                    } else {
                        // Empty item to maintain scroll position
                        item(key = "favorites") {
                        }
                    }

                    if (isSearchEmpty && profiles.size > 1 && allAppsEnabled) {
                        val visibleProfiles by derivedStateOf {
                            profiles.filter { profileStates[it.type]?.hidden == false }
                        }
                        val selectedProfile = visibleProfiles.getOrNull(selectedAppProfileIndex) ?: visibleProfiles.firstOrNull()
                        AppResults(
                            apps = when (selectedProfile?.type) {
                                Profile.Type.Private -> privateApps
                                Profile.Type.Work -> workApps
                                else -> apps
                            },
                            highlightedItem = bestMatch as? Application,
                            profiles = visibleProfiles,
                            profileStates = profileStates,
                            selectedProfile = visibleProfiles.getOrNull(selectedAppProfileIndex),
                            onProfileSelected = {
                                selectedAppProfileIndex = visibleProfiles.indexOf(it)
                                onHideKeyboard()
                            },
                            onProfileLockChange = { p, l ->
                                viewModel.setProfileLock(p, l)
                            },
                            columns = columns,
                            reverse = reverse,
                            showProfileLockControls = hasProfilesPermission,
                            letterRows = letterRows.takeIf { byLetter },
                            showList = showList,
                            selectedIndex = selectedAppIndex,
                            onSelect = { selectedAppIndex = it },
                        )
                    } else if (!isSearchEmpty || allAppsEnabled) {
                        AppResults(
                            letterRows = letterRows.takeIf { byLetter },
                            apps = apps,
                            highlightedItem = bestMatch as? Application,
                            columns = columns,
                            reverse = reverse,
                            showList = showList,
                            selectedIndex = selectedAppIndex,
                            onSelect = { selectedAppIndex = it },
                        )
                    }

                }

        if (byLetter && letterRows.size > 8) {
            val letters = remember(letterRows) { letterRows.map { it.group }.distinct() }
            LetterRail(
                letters,
                Modifier.padding(
                    top = paddingValues.calculateTopPadding(), bottom = paddingValues.calculateBottomPadding(),
                ),
            ) { index ->
                val row = letterRows.indexOfFirst { it.group == letters.getOrNull(index) }
                // After the favorites and the tabs of the profiles
                if (row >= 0) scope.launch { state.scrollToItem(row + if (hasTabs && shownProfiles.size > 1) 2 else 1) }
            }
        }
    }


    val sheetManager = LocalBottomSheetManager.current
    HiddenItemsSheet(
        expanded = sheetManager.hiddenItemsSheetShown.value,
        items = hiddenResults,
        onDismiss = { sheetManager.dismissHiddenItemsSheet() })
}


fun LazyListScope.SingleResult(
    highlight: Boolean = false,
    content: @Composable (() -> Unit)?
) {
    if (content == null) return
    item {
        LauncherCard(
            modifier = Modifier
                .padding(
                    horizontal = 8.dp,
                    vertical = 4.dp,
                ),
            color = if (highlight) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface.copy(MaterialTheme.transparency.surface)
        ) {
            content()
        }
    }
}

