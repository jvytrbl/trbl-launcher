package de.mm20.launcher2.ui.launcher.homepages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import org.koin.compose.koinInject
import de.mm20.launcher2.badges.Badge
import de.mm20.launcher2.badges.BadgeService
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.icons.IconService
import androidx.compose.runtime.State
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.glass.LocalGlassWallpaper
import de.mm20.launcher2.ui.glass.glass
import de.mm20.launcher2.ui.ktx.toPixels
import de.mm20.launcher2.ui.locals.LocalDimWallpaper
import de.mm20.launcher2.ui.locals.LocalGridSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.spring
import de.mm20.launcher2.ui.diagnostics.PerformanceMonitor

private val DockHeight = 84.dp
private val DotsHeight = 30.dp
private val EdgeWidth = 56.dp
private val FadeHeight = 28.dp

/** Icon, label and a 26 dp gap, as in the mockup */
private val RowHeight = 108.dp
private const val EdgeDelay = 420L

/** Where a dragged item can be dropped, besides a cell or the dock */
private enum class DropAction { Remove, Info, Uninstall }

/** Where a dragged item came from */
private sealed interface DragSource {
    data class Slot(val slot: HomeSlot) : DragSource
    data class InFolder(val folder: HomeSlot, val key: String) : DragSource
    data class AppList(val key: String) : DragSource
}

/** Drag and drop. Positions are relative to the pages' root. */
private class DragState {
    var item by mutableStateOf<HomeItem?>(null)
    var source by mutableStateOf<DragSource?>(null)
    var position by mutableStateOf(Offset.Zero)
    var hoverSlot by mutableStateOf<HomeSlot?>(null)
    var hoverAction by mutableStateOf<DropAction?>(null)
    var edgeSince = 0L

    /** -1 or 1 while the finger is at the left or right edge */
    var edgeSide by mutableStateOf(0)

    fun hides(slot: HomeSlot) = (source as? DragSource.Slot)?.slot == slot

    fun clear() {
        item = null; source = null; hoverSlot = null; hoverAction = null; edgeSince = 0L; edgeSide = 0
    }
}

/** Where cells, dock slots, folder apps and drop actions are, to find what is under the finger */
private class Geometry {
    var root: LayoutCoordinates? = null
    val slots = mutableMapOf<HomeSlot, Rect>()
    val actions = mutableMapOf<DropAction, Rect>()
    val folderApps = mutableMapOf<String, Rect>()

    fun place(coordinates: LayoutCoordinates): Rect? {
        val r = root ?: return null
        if (!r.isAttached || !coordinates.isAttached) return null
        return r.localBoundingBoxOf(coordinates, clipBounds = false)
    }

    fun fromWindow(position: Offset): Offset? = root?.takeIf { it.isAttached }?.windowToLocal(position)
}

/**
 * The clock and widgets page, followed by pages of apps, with page dots and a dock that stay
 * in place. Hold an app to rearrange: drag it to another cell, onto an app to make a folder,
 * to the dock, or to the actions on top. Apps can also be dragged here from the app list.
 * @param onPageChange told which page is shown, 0 for the clock and widgets page
 * @param onDragFromAppList called when an app is dragged out of the app list, to close it
 * @param homePage the clock and widgets page, which ends this much above the bottom
 */
@Composable
internal fun HomePages(
    modifier: Modifier,
    insets: PaddingValues,
    onEditModeChange: (Boolean) -> Unit,
    onPageChange: (Int) -> Unit,
    onDragFromAppList: () -> Unit,
    homePage: @Composable (cutOff: Dp) -> Unit,
) {
    val viewModel: HomePagesVM = viewModel()
    val storedLayout by viewModel.layout.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val layout = storedLayout ?: HomeLayout()

    val pager = rememberPagerState { 1 + layout.pages.size }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val density = LocalDensity.current

    var editMode by remember { mutableStateOf(false) }
    var openFolder by remember { mutableStateOf<HomeSlot?>(null) }
    val drag = remember { DragState() }
    val geometry = remember { Geometry() }
    var rootWidth by remember { mutableStateOf(0) }

    val currentLayout by rememberUpdatedState(layout)
    val currentApps by rememberUpdatedState(apps)
    val currentOnEditModeChange by rememberUpdatedState(onEditModeChange)
    val currentOnDragFromAppList by rememberUpdatedState(onDragFromAppList)

    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect(onPageChange) }
    LaunchedEffect(pager) {
        snapshotFlow {
            when {
                openFolder != null -> "Home: folder"
                editMode -> "Home: rearranging"
                pager.currentPage == 0 -> "Home: page 1"
                else -> "Home: app pages"
            }
        }.collect { PerformanceMonitor.homeScene = it }
    }

    fun setEditMode(on: Boolean) {
        if (editMode == on) return
        editMode = on
        currentOnEditModeChange(on)
        if (!on) viewModel.removeEmptyPages()
    }
    // Added again whenever they change, so that they come before the launcher's own back handling
    key(editMode, openFolder) {
        BackHandler(editMode && openFolder == null) { setEditMode(false) }
        BackHandler(openFolder != null) { openFolder = null }
    }

    fun startDrag(item: HomeItem, source: DragSource, position: Offset) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        setEditMode(true)
        openFolder = null
        drag.item = item
        drag.source = source
        drag.position = position
    }

    fun moveDrag(position: Offset, time: Long) {
        if (drag.item == null) return
        drag.position = position
        drag.hoverAction = actionAt(geometry, position)
        drag.hoverSlot = if (drag.hoverAction != null) null
        else slotAt(geometry, position, pager.currentPage - 1)

        // Held at an edge: the next or previous page, or a new one after the last
        val edge = with(density) { EdgeWidth.toPx() }
        val atRight = position.x > rootWidth - edge
        val atLeft = position.x < edge
        drag.edgeSide = if (atRight) 1 else if (atLeft && pager.currentPage > 1) -1 else 0
        if (!(atRight || atLeft) || pager.isScrollInProgress) {
            drag.edgeSince = 0L
            return
        }
        if (drag.edgeSince == 0L) {
            drag.edgeSince = time
            return
        }
        if (time - drag.edgeSince < EdgeDelay) return
        drag.edgeSince = time
        val page = pager.currentPage
        scope.launch {
            if (atRight && page == pager.pageCount - 1) {
                val count = pager.pageCount
                viewModel.addPage()
                snapshotFlow { pager.pageCount }.first { it > count }
                pager.animateScrollToPage(count)
            } else if (atRight) {
                pager.animateScrollToPage(page + 1)
            } else if (page > 1) {
                pager.animateScrollToPage(page - 1)
            }
        }
    }

    fun dropDrag() {
        val item = drag.item
        val source = drag.source
        val target = drag.hoverSlot
        val action = drag.hoverAction
        drag.clear()
        if (item == null || source == null) return
        val app = (item as? HomeItem.App)?.let { currentApps[it.key] }
        when (action) {
            DropAction.Remove -> when (source) {
                is DragSource.Slot -> viewModel.remove(source.slot)
                is DragSource.InFolder -> viewModel.removeFromFolder(source.folder, source.key)
                is DragSource.AppList -> {}
            }
            DropAction.Info -> app?.openAppDetails(context)
            DropAction.Uninstall -> app?.uninstall(context)
            null -> if (target != null) when (source) {
                is DragSource.Slot -> viewModel.move(source.slot, target)
                is DragSource.InFolder -> viewModel.moveOutOfFolder(source.folder, source.key, target)
                is DragSource.AppList -> viewModel.place(source.key, target)
            }
        }
    }

    // The home button always leads back to the clock and widgets page
    LaunchedEffect(Unit) {
        HomeButtonEvents.presses.collect {
            if (drag.item != null) return@collect
            openFolder = null
            setEditMode(false)
            pager.animateScrollToPage(0)
        }
    }

    // An app dragged out of the app list: the list closes and the drag goes on here
    LaunchedEffect(Unit) {
        HomeDragBus.events.collect { event ->
            when (event) {
                is HomeDragBus.Event.Start -> {
                    if (currentApps[event.key] == null) return@collect
                    currentOnDragFromAppList()
                    if (pager.currentPage == 0) scope.launch { pager.animateScrollToPage(1) }
                    val position = geometry.fromWindow(event.position) ?: return@collect
                    startDrag(HomeItem.App(event.key), DragSource.AppList(event.key), position)
                }

                is HomeDragBus.Event.Move ->
                    geometry.fromWindow(event.position)?.let { moveDrag(it, event.time) }

                HomeDragBus.Event.Drop -> dropDrag()
                HomeDragBus.Event.Cancel -> drag.clear()
            }
        }
    }

    // The keyboard does not push the pages up: it only appears for a folder's name
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val bottomInset = maxOf(
        insets.calculateBottomPadding() - keyboard,
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    )
    val reserved = bottomInset + DockHeight + DotsHeight + 20.dp

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                geometry.root = it
                rootWidth = it.size.width
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val start = down.position
                    val folder = openFolder
                    val folderKey = if (folder != null) {
                        geometry.folderApps.entries.firstOrNull { it.value.contains(start) }?.key
                    } else null
                    val slot = if (folder == null) slotAt(geometry, start, pager.currentPage - 1) else null
                    // The clock page has its own long press; an open folder only lets its apps be dragged
                    if (folder != null && folderKey == null) return@awaitEachGesture
                    if (folder == null && pager.currentPage == 0 && slot !is HomeSlot.Dock) return@awaitEachGesture

                    // Watches, without taking the touch from scrolling and clicks, until it is a long press
                    var ended = false
                    var released = false
                    val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                released = true
                                ended = true
                                break
                            }
                            if ((change.position - start).getDistance() > viewConfiguration.touchSlop) {
                                ended = true
                                break
                            }
                        }
                    } == null
                    if (!timedOut || ended) {
                        // A tap on an empty spot ends rearranging
                        if (released && editMode && folder == null &&
                            (slot == null || currentLayout[slot] == null)
                        ) {
                            setEditMode(false)
                        }
                        return@awaitEachGesture
                    }

                    if (folder != null && folderKey != null) {
                        startDrag(HomeItem.App(folderKey), DragSource.InFolder(folder, folderKey), start)
                    } else {
                        val item = slot?.let { currentLayout[it] }
                        if (item != null) startDrag(item, DragSource.Slot(slot), start)
                        else {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            setEditMode(true)
                        }
                    }
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes
                            .firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        moveDrag(change.position, change.uptimeMillis)
                    }
                    dropDrag()
                }
            }
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            userScrollEnabled = drag.item == null,
        ) { page ->
            if (page == 0) {
                // Ends above the dots and the dock, fading out, so that nothing scrolls behind them
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = reserved)
                        .fadeBottom(FadeHeight)
                ) {
                    homePage(reserved)
                }
            } else {
                AppPage(
                    page = page - 1,
                    layout = layout,
                    apps = apps,
                    editMode = editMode,
                    drag = drag,
                    geometry = geometry,
                    onOpenFolder = { openFolder = it },
                    topPadding = insets.calculateTopPadding() + if (editMode) 56.dp else 16.dp,
                    bottomPadding = reserved,
                )
            }
        }

        AnimatedVisibility(
            visible = editMode,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = insets.calculateTopPadding()),
        ) {
            DropActions(drag, geometry)
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomInset + 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(DotsHeight), contentAlignment = Alignment.Center) {
                if (editMode && drag.item == null) {
                    DoneButton { setEditMode(false) }
                } else {
                    PageDots(count = pager.pageCount, current = pager.currentPage) {
                        scope.launch { pager.animateScrollToPage(it) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Dock(layout, apps, editMode, drag, geometry, onOpenFolder = { openFolder = it })
        }

        val folderSlot = openFolder
        val folder = folderSlot?.let { layout[it] as? HomeItem.Folder }
        LaunchedEffect(folderSlot, folder == null) {
            // Closes when the folder is gone, for example after its second to last app was moved out
            if (folderSlot != null && folder == null && storedLayout != null) openFolder = null
        }
        AnimatedVisibility(
            visible = folder != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(200)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { openFolder = null }
            )
        }
        AnimatedVisibility(
            visible = folder != null,
            enter = fadeIn(tween(220)) + scaleIn(spring(dampingRatio = 0.75f, stiffness = 500f), 0.85f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), 0.9f),
            modifier = Modifier
                .align(Alignment.Center)
                .imePadding(),
        ) {
            // Keeps showing the last folder while it closes
            var shown by remember { mutableStateOf(folder) }
            var shownSlot by remember { mutableStateOf(folderSlot) }
            if (folder != null) {
                shown = folder; shownSlot = folderSlot
            }
            val f = shown
            val s = shownSlot
            if (f != null && s != null) {
                FolderPanel(
                    folder = f,
                    apps = apps,
                    geometry = geometry,
                    onRename = { viewModel.renameFolder(s, it) },
                )
            }
        }

        // While dragging: where to hold to reach the next or previous page
        val dragging = drag.item != null
        val canGoBack = pager.currentPage > 1
        AnimatedVisibility(
            visible = dragging && canGoBack,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart),
        ) { PageEdge(left = true, active = drag.edgeSide == -1) }
        AnimatedVisibility(
            visible = dragging,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) { PageEdge(left = false, active = drag.edgeSide == 1, adds = pager.currentPage == pager.pageCount - 1) }

        val dragged = drag.item
        if (dragged != null) {
            val iconSize = homeIconSize()
            val half = with(density) { (iconSize / 2).toPx() }
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (drag.position.x - half).roundToInt(),
                            (drag.position.y - half * 1.6f).roundToInt(),
                        )
                    }
                    .graphicsLayer {
                        scaleX = 1.12f; scaleY = 1.12f
                        shadowElevation = 16.dp.toPx(); shape = CircleShape; clip = false
                    }
            ) {
                ItemIcon(dragged, apps, iconSize)
            }
        }
    }
}

/** A glass strip at the side of the screen; holding a dragged app there turns the page */
@Composable
private fun PageEdge(left: Boolean, active: Boolean, adds: Boolean = false) {
    val shape = if (left) RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
    else RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    val alpha by animateFloatAsState(if (active) 0.34f else 0.14f, label = "edge")
    Box(
        Modifier
            .width(if (active) 44.dp else 32.dp)
            .height(220.dp)
            .background(Color.White.copy(alpha = alpha), shape)
            .border(1.dp, Color.White.copy(alpha = alpha + 0.2f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (adds) R.drawable.add_24px else if (left) R.drawable.chevron_backward_24px else R.drawable.chevron_forward_24px),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Fades the bottom edge of the content to transparent */
private fun Modifier.fadeBottom(height: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = height.toPx().coerceAtMost(size.height)
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black,
                ((size.height - fade) / size.height) to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * The icon of [app], loaded only while it is shown. Unlike the app list's items, which keep
 * listening for changes once they have been shown, this stops when the icon leaves the screen.
 */
@Composable
private fun rememberIcon(app: Application, size: Dp): State<LauncherIcon?> {
    val iconService: IconService = koinInject()
    val sizePx = size.toPixels().toInt()
    val flow = remember(app.key, sizePx) { iconService.getIcon(app, sizePx) }
    return flow.collectAsStateWithLifecycle(null)
}

@Composable
private fun rememberBadge(app: Application): State<Badge?> {
    val badgeService: BadgeService = koinInject()
    val flow = remember(app.key) { badgeService.getBadge(app) }
    return flow.collectAsStateWithLifecycle(null)
}

@Composable
private fun homeIconSize(): Dp = (LocalGridSettings.current.iconSize * 5 / 4).dp

private fun slotAt(geometry: Geometry, position: Offset, page: Int): HomeSlot? =
    geometry.slots.entries.firstOrNull { (slot, rect) ->
        (slot is HomeSlot.Dock || (slot is HomeSlot.Cell && slot.page == page)) && rect.contains(position)
    }?.key

private fun actionAt(geometry: Geometry, position: Offset): DropAction? =
    geometry.actions.entries.firstOrNull { it.value.contains(position) }?.key

@Composable
private fun AppPage(
    page: Int,
    layout: HomeLayout,
    apps: Map<String, Application>,
    editMode: Boolean,
    drag: DragState,
    geometry: Geometry,
    onOpenFolder: (HomeSlot) -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
) {
    val cells = layout.pages.getOrNull(page)?.cells ?: return
    val top by animateDpAsState(topPadding, label = "top")
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(top = top, bottom = bottomPadding, start = 10.dp, end = 10.dp)
    ) {
        val cellWidth = maxWidth / HomeColumns
        // Rows stay close together from the top, as in the mockup, and only shrink on short screens
        val cellHeight = minOf(RowHeight, maxHeight / HomeRows)
        Column {
            for (row in 0 until HomeRows) {
                Row {
                    for (column in 0 until HomeColumns) {
                        val index = row * HomeColumns + column
                        val slot = HomeSlot.Cell(page, index)
                        Cell(
                            slot = slot,
                            item = cells.getOrNull(index).takeIf { !drag.hides(slot) },
                            apps = apps,
                            editMode = editMode,
                            highlighted = drag.hoverSlot == slot,
                            joining = drag.hoverSlot == slot && cells.getOrNull(index) != null,
                            geometry = geometry,
                            onOpenFolder = onOpenFolder,
                            modifier = Modifier.size(cellWidth, cellHeight),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Cell(
    slot: HomeSlot,
    item: HomeItem?,
    apps: Map<String, Application>,
    editMode: Boolean,
    highlighted: Boolean,
    joining: Boolean,
    geometry: Geometry,
    onOpenFolder: (HomeSlot) -> Unit,
    modifier: Modifier,
    showLabel: Boolean = true,
) {
    val iconSize = homeIconSize()
    Box(
        modifier.onGloballyPositioned { c -> geometry.place(c)?.let { geometry.slots[slot] = it } },
        contentAlignment = Alignment.Center,
    ) {
        val ring by animateFloatAsState(if (highlighted) 1f else 0f, tween(180), label = "ring")
        if (ring > 0f || (editMode && item == null)) {
            // On an app, a larger rounded square shows that the two will make a folder
            val shape = if (joining) RoundedCornerShape(iconSize * 0.4f) else CircleShape
            Box(
                Modifier
                    .size(iconSize + if (joining) 20.dp else 8.dp)
                    .offset(y = if (showLabel) (-9).dp else 0.dp)
                    .scale(0.85f + 0.15f * ring)
                    .background(Color.White.copy(alpha = 0.06f + 0.16f * ring), shape)
                    .border(BorderStroke(1.5.dp, Color.White.copy(alpha = 0.3f + 0.5f * ring)), shape)
            )
        }
        if (item != null) {
            val scale by animateFloatAsState(if (joining) 0.88f else 1f, label = "join")
            Box(Modifier.scale(scale)) {
                when (item) {
                    is HomeItem.App -> apps[item.key]?.let { AppCell(it, iconSize, editMode, showLabel) }
                    is HomeItem.Folder -> FolderCell(item, apps, iconSize, editMode, showLabel) { onOpenFolder(slot) }
                }
            }
        }
    }
}

/** A slight wobble while rearranging, so it is clear that apps can be moved */
@Composable
private fun Modifier.wobble(on: Boolean, seed: Int): Modifier {
    if (!on) return this
    val transition = rememberInfiniteTransition(label = "wobble")
    val angle by transition.animateFloat(
        initialValue = -1.4f, targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(260 + seed % 4 * 25), RepeatMode.Reverse),
        label = "angle",
    )
    return graphicsLayer { rotationZ = angle }
}

@Composable
private fun AppCell(
    app: Application,
    iconSize: Dp,
    editMode: Boolean,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel: HomePagesVM = viewModel()
    val icon by rememberIcon(app, iconSize)
    val badge by rememberBadge(app)
    val context = LocalContext.current
    var bounds by remember { mutableStateOf(IntRect.Zero) }
    val label = app.labelOverride ?: app.label
    Column(
        modifier = modifier
            .wobble(editMode, app.key.hashCode())
            .clickable(
                enabled = !editMode,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { viewModel.launch(app, context, bounds) }
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShapedLauncherIcon(
            modifier = Modifier.onGloballyPositioned { bounds = it.boundsInWindow().roundToIntRect() },
            size = iconSize,
            icon = { icon },
            badge = { badge },
        )
        if (showLabel) Label(label)
    }
}

@Composable
private fun FolderIcon(folder: HomeItem.Folder, apps: Map<String, Application>, iconSize: Dp) {
    val shape = RoundedCornerShape(iconSize * 0.34f)
    Box(
        Modifier
            .size(iconSize)
            .background(Color.White.copy(alpha = 0.18f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.42f), shape)
            .padding(iconSize * 0.12f)
    ) {
        Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxSize()) {
            for (r in 0..1) Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                for (c in 0..1) {
                    val app = folder.keys.getOrNull(r * 2 + c)?.let { apps[it] }
                    if (app != null) MiniIcon(app, iconSize * 0.34f) else Spacer(Modifier.size(iconSize * 0.34f))
                }
            }
        }
    }
}

@Composable
private fun FolderCell(
    folder: HomeItem.Folder,
    apps: Map<String, Application>,
    iconSize: Dp,
    editMode: Boolean,
    showLabel: Boolean,
    onOpen: () -> Unit,
) {
    Column(
        modifier = Modifier
            .wobble(editMode, folder.name.hashCode())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpen,
            )
            .semantics { contentDescription = folder.name },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FolderIcon(folder, apps, iconSize)
        if (showLabel) Label(folder.name)
    }
}

/** An open folder: its name, which can be typed over, and its apps */
@Composable
private fun FolderPanel(
    folder: HomeItem.Folder,
    apps: Map<String, Application>,
    geometry: Geometry,
    onRename: (String) -> Unit,
) {
    val shape = RoundedCornerShape(34.dp)
    val focusManager = LocalFocusManager.current
    var name by remember(folder.keys.firstOrNull()) { mutableStateOf(folder.name) }
    DisposableEffect(Unit) {
        onDispose {
            // A folder needs a name
            if (name.isBlank()) onRename(DefaultFolderName)
            geometry.folderApps.clear()
        }
    }
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .then(glassModifier(shape))
            // Taps on the panel itself do not close it
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(top = 18.dp, bottom = 24.dp, start = 8.dp, end = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val nameLabel = stringResource(R.string.home_folder_name)
        Row(
            modifier = Modifier
                .padding(bottom = 18.dp)
                .width(240.dp)
                .height(46.dp)
                .background(Color.White.copy(alpha = 0.08f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = name,
                onValueChange = {
                    name = it.take(24)
                    if (name.isNotBlank()) onRename(name)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(color = Color.White, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = nameLabel },
            )
            Icon(
                painterResource(R.drawable.edit_20px),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
        }
        val iconSize = homeIconSize()
        val rows = folder.keys.chunked(HomeColumns)
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            for (row in rows) {
                Row {
                    for (key in row) {
                        val app = apps[key]
                        Box(
                            Modifier
                                .width(84.dp)
                                .onGloballyPositioned { c -> geometry.place(c)?.let { geometry.folderApps[key] = it } },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (app != null) AppCell(app, iconSize, editMode = false, showLabel = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniIcon(app: Application, size: Dp) {
    val icon by rememberIcon(app, size)
    ShapedLauncherIcon(size = size, icon = { icon })
}

@Composable
private fun ItemIcon(item: HomeItem, apps: Map<String, Application>, size: Dp) {
    when (item) {
        is HomeItem.App -> apps[item.key]?.let { app ->
            val icon by rememberIcon(app, size)
            ShapedLauncherIcon(size = size, icon = { icon })
        }

        is HomeItem.Folder -> FolderIcon(item, apps, size)
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .width(84.dp)
            .padding(top = 5.dp),
        style = MaterialTheme.typography.bodySmall.copy(
            shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 6f)
        ),
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun glassModifier(shape: RoundedCornerShape): Modifier {
    val wallpaper = LocalGlassWallpaper.current
    return if (wallpaper != null) {
        Modifier.glass(
            wallpaper = wallpaper,
            tint = MaterialTheme.colorScheme.surface,
            shape = shape,
            dim = LocalDimWallpaper.current,
        )
    } else {
        Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), shape)
    }
}

@Composable
private fun Dock(
    layout: HomeLayout,
    apps: Map<String, Application>,
    editMode: Boolean,
    drag: DragState,
    geometry: Geometry,
    onOpenFolder: (HomeSlot) -> Unit,
) {
    val shape = RoundedCornerShape(32.dp)
    val dockLabel = stringResource(R.string.home_dock)
    Row(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .height(DockHeight)
            .then(glassModifier(shape))
            .padding(horizontal = 8.dp)
            .semantics { contentDescription = dockLabel },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until DockSize) {
            val slot = HomeSlot.Dock(i)
            Cell(
                slot = slot,
                item = layout.dock.getOrNull(i).takeIf { !drag.hides(slot) },
                apps = apps,
                editMode = editMode,
                highlighted = drag.hoverSlot == slot,
                joining = drag.hoverSlot == slot && layout.dock.getOrNull(i) != null,
                geometry = geometry,
                onOpenFolder = onOpenFolder,
                modifier = Modifier
                    .weight(1f)
                    .height(DockHeight),
                showLabel = false,
            )
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, onSelect: (Int) -> Unit) {
    Row(
        // Faintly darker behind the dots, so that they show on bright wallpapers
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.16f), CircleShape)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until count) {
            val width by animateDpAsState(if (i == current) 22.dp else 7.dp, label = "dot")
            val label = stringResource(R.string.home_page_number, i + 1)
            Box(
                Modifier
                    .size(26.dp)
                    .clickable { onSelect(i) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width, 7.dp)
                        .background(Color.White.copy(alpha = if (i == current) 1f else 0.45f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun DoneButton(onClick: () -> Unit) {
    Box(
        Modifier
            .height(36.dp)
            .background(Color.White, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.action_done), color = Color(0xFF111114), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun DropActions(drag: DragState, geometry: Geometry) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        DropTarget(DropAction.Remove, R.drawable.close_20px, R.string.home_remove, drag, geometry)
        DropTarget(DropAction.Info, R.drawable.info_20px, R.string.menu_app_info, drag, geometry)
        DropTarget(DropAction.Uninstall, R.drawable.delete_24px, R.string.menu_uninstall, drag, geometry)
    }
}

@Composable
private fun DropTarget(action: DropAction, icon: Int, label: Int, drag: DragState, geometry: Geometry) {
    val hovered = drag.hoverAction == action
    val shape = RoundedCornerShape(20.dp)
    val scale by animateFloatAsState(if (hovered) 1.1f else 1f, label = "target")
    Row(
        modifier = Modifier
            .scale(scale)
            .onGloballyPositioned { c -> geometry.place(c)?.let { geometry.actions[action] = it.inflate(12f) } }
            .then(glassModifier(shape))
            .background(Color.White.copy(alpha = if (hovered) 0.3f else 0f), shape)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(stringResource(label), color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}
