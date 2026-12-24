package de.mm20.launcher2.ui.launcher.scaffold.components

import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.mm20.launcher2.preferences.WidgetScreenTarget
import de.mm20.launcher2.preferences.ui.ClockWidgetSettings
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.ktx.toDp
import de.mm20.launcher2.ui.launcher.homepages.HomePages
import de.mm20.launcher2.ui.launcher.scaffold.LauncherScaffoldState
import de.mm20.launcher2.ui.launcher.widgets.WidgetColumn
import de.mm20.launcher2.ui.launcher.widgets.clock.ClockWidget
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal object ClockAndWidgetsHomeComponent : ScaffoldComponent() {
    private var editMode by mutableStateOf(false)
    private val scrollState = ScrollState(0)

    /** 0 for the clock and widgets page, then the app pages */
    private var currentPage by mutableIntStateOf(0)

    // The app pages do not scroll up or down, so swipes there always reach the gestures
    override val isAtTop: State<Boolean?> = derivedStateOf {
        currentPage != 0 || !scrollState.canScrollBackward
    }

    override val isAtBottom: State<Boolean?> = derivedStateOf {
        currentPage != 0 || !scrollState.canScrollForward || scrollState.value == 0
    }

    override val drawBackground: Boolean = false

    // In note widget
    override val hasIme: Boolean = true

    override val showSearchBar: Boolean = false

    @Composable
    override fun Component(
        modifier: Modifier,
        insets: PaddingValues,
        state: LauncherScaffoldState
    ) {
        val scope = rememberCoroutineScope()

        val clockWidgetSettings: ClockWidgetSettings = koinInject()
        val fillHeight by clockWidgetSettings.fillHeight.collectAsStateWithLifecycle(null)

        if (fillHeight == null) return

        val topPadding = animateDpAsState(if (editMode) 80.dp else 0.dp)
        val previousScroll = remember { mutableIntStateOf(scrollState.value) }

        LaunchedEffect(
            scrollState.value,
            scrollState.canScrollForward,
            scrollState.canScrollBackward
        ) {
            val delta = scrollState.value - previousScroll.intValue
            previousScroll.intValue = scrollState.value
            if (!editMode) {
                state.onComponentScroll(delta.toFloat())
            }
        }

        // A lock kept from before a restart belongs to an edit mode that is gone
        LaunchedEffect(state) {
            if (!editMode && !state.isSettledOnSecondaryPage) state.unlock()
        }

        HomePages(
            modifier = modifier,
            insets = insets,
            onEditModeChange = { on ->
                scope.launch {
                    if (on) {
                        state.lock(hideSearchBar = true)
                    } else {
                        // Always shows the search bar again, whatever hid it meanwhile
                        state.unlock()
                        state.resetSearchBarOffset()
                    }
                }
            },
            onPageChange = {
                // Page 1 slides the search bar away while scrolling; the other pages do not scroll,
                // so it would stay away there
                if (it != currentPage) scope.launch { state.resetSearchBarOffset() }
                currentPage = it
            },
            // The lyrics page has no search bar: it slides away with the swipe
            onLyricsShown = { state.homeSearchBarPush = it },
            onDragFromAppList = { state.navigateBack(fast = true) },
        ) { cutOff ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, enabled = !state.isDragged)
                .padding(horizontal = 8.dp)
                // Read while arranging: only moves what is there, without building it again
                .layout { measurable, constraints ->
                    val top = topPadding.value.roundToPx()
                    val placeable = measurable.measure(constraints.offset(vertical = -top))
                    layout(placeable.width, placeable.height + top) { placeable.place(0, top) }
                }
                .padding(
                    top = insets.calculateTopPadding(),
                    start = insets.calculateStartPadding(LayoutDirection.Ltr),
                    end = insets.calculateEndPadding(LayoutDirection.Ltr),
                    // The page already ends above the dock
                    bottom = 16.dp,
                ),
        ) {
            val bottomPadding by animateDpAsState(
                if (fillHeight == true && scrollState.value == 0) 0.dp
                else 0.dp
            )

            ClockWidget(
                modifier = Modifier
                    .fillMaxWidth()
                    then if (fillHeight == true) {
                        Modifier
                            .padding(bottom = bottomPadding)
                            .height(state.size.height.toDp() - insets.calculateTopPadding() - cutOff - 16.dp)
                } else Modifier,
                editMode = editMode,
                fillScreenHeight = fillHeight == true,
            )
            WidgetColumn(
                modifier = Modifier
                    .padding(top = 16.dp),
                editMode = editMode,
                onEditModeChange = {
                    scope.launch { state.lock(hideSearchBar = true) }
                    editMode = it
                },
                parentId = WidgetScreenTarget.Default.id.toString(),
            )
        }
        }
        if (editMode) {
            BackHandler {
                editMode = false
                scope.launch { state.unlock() }
            }
        }
        AnimatedVisibility(
            editMode,
            modifier = Modifier.zIndex(10f),
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.menu_edit_widgets)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            editMode = false
                            scope.launch { state.unlock() }
                        }
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back_24px),
                            stringResource(R.string.action_done)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    }

    override suspend fun onDismiss(state: LauncherScaffoldState) {
        super.onDismiss(state)
        scrollState.scrollTo(0)
    }
}
