package de.mm20.launcher2.ui.launcher.homepages

import de.mm20.launcher2.ui.component.LocalSmokeIcons
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import de.mm20.launcher2.ui.diagnostics.DrawParts
import de.mm20.launcher2.ui.glass.GlassStyle
import de.mm20.launcher2.widgets.NotesWidget
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onPlaced
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.staticCompositionLocalOf
import de.mm20.launcher2.ui.component.fadeBottom
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.foundation.pager.PagerState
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
import androidx.compose.animation.core.spring
import de.mm20.launcher2.ui.diagnostics.PerformanceMonitor
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.DpSize
import de.mm20.launcher2.ui.base.LocalAppWidgetHost
import de.mm20.launcher2.ui.launcher.sheets.WidgetPickerSheet
import de.mm20.launcher2.ui.launcher.widgets.WidgetItem
import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.CalendarWidget
import de.mm20.launcher2.widgets.Widget
import kotlin.math.ceil
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import kotlin.math.abs
import de.mm20.launcher2.ui.launcher.player.LyricsHomePage
import androidx.compose.runtime.withFrameNanos

private val DockHeight = 84.dp
private val DotsHeight = 30.dp
private val EdgeWidth = 56.dp
private val FadeHeight = 28.dp

/** Icon, label and a 26 dp gap, as in the mockup */
private val RowHeight = 108.dp

/** Rows grow to fill the page down to the dots, up to this */
private val RowMaxHeight = 124.dp

/** Room above the page for Remove, App info and Uninstall while rearranging */
private val ActionsHeight = 40.dp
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

    /** The order of the open folder's apps while one of them is dragged inside it */
    var folderKeys by mutableStateOf<List<String>?>(null)
    var source by mutableStateOf<DragSource?>(null)
    var position by mutableStateOf(Offset.Zero)
    var hoverSlot by mutableStateOf<HomeSlot?>(null)
    var hoverAction by mutableStateOf<DropAction?>(null)
    var edgeSince = 0L

    /** A widget being moved: it, where the finger holds it, and the cell its corner goes to */
    var widget by mutableStateOf<PlacedWidget?>(null)
    var widgetSize by mutableStateOf(Size.Zero)
    var grab = Offset.Zero
    var widgetTarget by mutableStateOf<Pair<Int, Int>?>(null)

    val isActive get() = item != null || widget != null

    /** -1 or 1 while the finger is at the left or right edge */
    var edgeSide by mutableStateOf(0)

    fun hides(slot: HomeSlot) = (source as? DragSource.Slot)?.slot == slot

    fun clear() {
        folderKeys = null
        item = null; source = null; hoverSlot = null; hoverAction = null; edgeSince = 0L; edgeSide = 0
        widget = null; widgetTarget = null
    }
}

/** The things of one kind on the screen, by key, and where they are when asked */
private class Places<K>(private val geometry: Geometry) {
    private val coordinates = mutableMapOf<K, LayoutCoordinates>()

    operator fun set(key: K, value: LayoutCoordinates) { coordinates[key] = value }
    operator fun get(key: K): Rect? = coordinates[key]?.let { geometry.place(it) }
    fun remove(key: K) { coordinates.remove(key) }

    /** The first at [position], of those that [filter] lets through */
    fun at(position: Offset, margin: Float = 0f, filter: (K) -> Boolean = { true }): K? =
        coordinates.entries.firstOrNull { (key, value) ->
            filter(key) && geometry.place(value)?.inflate(margin)?.contains(position) == true
        }?.key
}

/**
 * Where cells, dock slots, folder apps and drop actions are, to find what is under the finger. Only
 * worked out then: keeping it up to date for every icon takes long in each frame of a swipe, or
 * while the icons wobble.
 */
private class Geometry {
    var root: LayoutCoordinates? = null
    val slots = Places<HomeSlot>(this)
    val actions = Places<DropAction>(this)

    /** The open folder's panel, and the grid of apps in it */
    var folderPanelCoordinates: LayoutCoordinates? = null
    var folderGridCoordinates: LayoutCoordinates? = null
    val folderPanel get() = folderPanelCoordinates?.let(::place)
    val folderGrid get() = folderGridCoordinates?.let(::place)

    /** The icons of the folders, which open folders grow out of */
    val folderIcons = Places<HomeSlot>(this)

    /** The folder that is open or on its way, whose icon is part of the motion and not in its cell */
    var movingFolder by mutableStateOf<HomeSlot?>(null)

    /** Widgets by id, and the page of each */
    val widgets = Places<String>(this)
    val widgetPages = mutableMapOf<String, Int>()

    /** Resize handles of widgets, which the long press leaves alone */
    val handles = Places<String>(this)

    /** The cell grid of each app page */
    val grids = Places<Int>(this)

    fun cellSize(page: Int): Size? = grids[page]?.let { Size(it.width / HomeColumns, it.height / HomeRows) }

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
 * @param onLyricsShown told how much of the lyrics page is shown, 0 to 1, while swiping
 * @param onDragFromAppList called when an app is dragged out of the app list, to close it
 * @param homePage the clock and widgets page, which ends this much above the bottom
 */
@Composable
internal fun HomePages(
    modifier: Modifier,
    insets: PaddingValues,
    onEditModeChange: (Boolean) -> Unit,
    onPageChange: (Int) -> Unit,
    onLyricsShown: (Float) -> Unit,
    onDragFromAppList: suspend () -> Unit,
    homePage: @Composable (cutOff: Dp) -> Unit,
) {
    val viewModel: HomePagesVM = viewModel()
    val storedLayout by viewModel.layout.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val layout = storedLayout ?: HomeLayout()

    // While music plays or is paused, the lyrics page comes before page 1. Pages are counted
    // from page 1 (0) on, so the lyrics page is -1 and the pager's own numbers are one higher.
    val hasMusic = rememberHasMusic()
    val lead = if (hasMusic) 1 else 0
    val currentLead by rememberUpdatedState(lead)
    val pager = rememberPagerState { lead + 1 + layout.pages.size }
    // How many pages before page 1 the pager has already been moved for
    var appliedLead by remember { mutableIntStateOf(0) }
    fun current() = pager.currentPage - appliedLead
    KeepPageEffect(pager, lead, appliedLead) { appliedLead = it }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val density = LocalDensity.current

    var editMode by remember { mutableStateOf(false) }
    var pickWidget by remember { mutableStateOf(false) }
    val widgets by viewModel.widgets.collectAsStateWithLifecycle()
    viewModel.appWidgetHost = LocalAppWidgetHost.current
    var openFolder by remember { mutableStateOf<HomeSlot?>(null) }
    val drag = remember { DragState() }
    val geometry = remember { Geometry() }
    var rootWidth by remember { mutableStateOf(0) }

    val currentLayout by rememberUpdatedState(layout)
    val currentApps by rememberUpdatedState(apps)
    val currentOnEditModeChange by rememberUpdatedState(onEditModeChange)
    val currentOnDragFromAppList by rememberUpdatedState(onDragFromAppList)

    LaunchedEffect(pager) { snapshotFlow { current() }.collect(onPageChange) }
    LyricsShownEffect(pager, { currentLead }, { appliedLead }, onLyricsShown)
    LaunchedEffect(pager) {
        snapshotFlow {
            when {
                openFolder != null -> "Home: folder"
                editMode -> "Home: rearranging"
                current() < 0 -> "Home: lyrics"
                current() == 0 -> "Home: page 1"
                else -> "Home: app pages"
            }
        }.collect { PerformanceMonitor.homeScene = it }
    }

    val isRearranging = remember { { editMode } }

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

    /** Lifts an app inside the open folder, which stays open until the app leaves it */
    fun startFolderDrag(folder: HomeSlot, key: String, position: Offset) {
        val item = currentLayout[folder] as? HomeItem.Folder ?: return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        drag.item = HomeItem.App(key)
        drag.source = DragSource.InFolder(folder, key)
        drag.folderKeys = item.keys
        drag.position = position
    }

    fun startWidgetDrag(widget: PlacedWidget, bounds: Rect, position: Offset) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        setEditMode(true)
        drag.widget = widget
        drag.widgetSize = bounds.size
        drag.grab = position - bounds.topLeft
        drag.position = position
    }

    fun moveDrag(position: Offset, time: Long) {
        if (!drag.isActive) return
        drag.position = position
        val folderKeys = drag.folderKeys
        val fromFolder = drag.source as? DragSource.InFolder
        if (folderKeys != null && fromFolder != null) {
            val panel = geometry.folderPanel
            val grid = geometry.folderGrid
            if (openFolder != null && panel != null && grid != null &&
                panel.inflate(with(density) { 12.dp.toPx() }).contains(position)
            ) {
                val index = folderIndexAt(grid, position, folderKeys.size, nearest = true)
                if (index != null && folderKeys.indexOf(fromFolder.key) != index) {
                    drag.folderKeys = folderKeys.withKeyAt(fromFolder.key, index)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                return
            }
            // Out of the folder: it closes, and the app can go anywhere
            drag.folderKeys = null
            setEditMode(true)
            openFolder = null
        }
        drag.hoverAction = actionAt(geometry, position)
        val page = current() - 1
        val widget = drag.widget
        if (widget != null) {
            // The cell under the widget's top left corner
            val grid = geometry.grids[page]
            val cell = geometry.cellSize(page)
            drag.widgetTarget = if (drag.hoverAction != null || grid == null || cell == null) null else {
                val corner = position - drag.grab - grid.topLeft
                ((corner.x / cell.width).roundToInt().coerceIn(0, HomeColumns - widget.w)) to
                        ((corner.y / cell.height).roundToInt().coerceIn(0, HomeRows - widget.h))
            }
        } else {
            drag.hoverSlot = if (drag.hoverAction != null) null
            else slotAt(geometry, position, page)?.takeIf { slot ->
                // Cells under a widget take no apps
                slot !is HomeSlot.Cell || currentLayout.pages.getOrNull(slot.page)?.isCovered(slot.index) != true
            }
        }

        // Held at an edge: the next or previous page, or a new one after the last
        val edge = with(density) { EdgeWidth.toPx() }
        val atRight = position.x > rootWidth - edge
        val atLeft = position.x < edge
        drag.edgeSide = if (atRight) 1 else if (atLeft && current() > 1) -1 else 0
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
        val shown = pager.currentPage
        scope.launch {
            if (atRight && shown == pager.pageCount - 1) {
                val count = pager.pageCount
                viewModel.addPage()
                snapshotFlow { pager.pageCount }.first { it > count }
                pager.animateScrollToPage(count)
            } else if (atRight) {
                pager.animateScrollToPage(shown + 1)
            } else if (shown > 1) {
                pager.animateScrollToPage(shown - 1)
            }
        }
    }

    fun dropDrag() {
        val widget = drag.widget
        if (widget != null) {
            val target = drag.widgetTarget
            val action = drag.hoverAction
            drag.clear()
            when {
                action == DropAction.Remove -> viewModel.removeWidget(widget.id)
                target != null && current() > 0 ->
                    viewModel.moveWidget(widget.id, current() - 1, target.first, target.second)
            }
            return
        }
        val item = drag.item
        val source = drag.source
        val folderKeys = drag.folderKeys
        if (folderKeys != null && source is DragSource.InFolder) {
            viewModel.reorderFolder(source.folder, folderKeys)
            drag.clear()
            return
        }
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

    // From another app, home leads back to the page that was left, and from there to the clock and widgets page
    HomeButtonEffect(pager, page1 = { currentLead }) {
        if (drag.item != null) return@HomeButtonEffect false
        openFolder = null
        setEditMode(false)
        true
    }

    // An app dragged out of the app list: the list closes and the drag goes on here
    LaunchedEffect(Unit) {
        HomeDragBus.events.collect { event ->
            when (event) {
                is HomeDragBus.Event.Start -> {
                    if (currentApps[event.key] == null) {
                        HomeDragBus.cancel()
                        return@collect
                    }
                    val position = geometry.fromWindow(event.position) ?: return@collect
                    // It has vibrated already, when the app was held
                    openFolder = null
                    drag.item = HomeItem.App(event.key)
                    drag.source = DragSource.AppList(event.key)
                    drag.position = position
                    scope.launch {
                        // At once: the app list still covers it
                        if (current() <= 0) pager.scrollToPage(currentLead + 1)
                        currentOnDragFromAppList()
                        // One after the other, as everything in the same moment is felt as a stop.
                        // This also hides the search bar, which would cover Remove.
                        if (drag.source is DragSource.AppList) setEditMode(true)
                    }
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
    // Page 1 has no dock: only the dots below it
    val reservedOnPage1 = bottomInset + DotsHeight + 16.dp
    val dockSpace = with(density) { (DockHeight + 8.dp).toPx() }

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
                        val keys = (currentLayout[folder] as? HomeItem.Folder)?.keys.orEmpty()
                        geometry.folderGrid?.let { folderIndexAt(it, start, keys.size) }?.let { keys[it] }
                    } else null
                    val slot = if (folder == null) slotAt(geometry, start, current() - 1) else null
                    val widgetHit = if (folder == null && current() > 0) {
                        geometry.widgets.at(start) { geometry.widgetPages[it] == current() - 1 }
                    } else null
                    // A resize handle has its own gesture
                    if (editMode && geometry.handles.at(start, margin = 8f) != null) return@awaitEachGesture
                    // The clock page has its own long press; an open folder only lets its apps be dragged
                    if (folder != null && folderKey == null) return@awaitEachGesture
                    // Page 1 has its own long press, and no dock
                    if (folder == null && current() <= 0) return@awaitEachGesture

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
                        if (released && editMode && folder == null && widgetHit == null &&
                            (slot == null || currentLayout[slot] == null)
                        ) {
                            setEditMode(false)
                        }
                        return@awaitEachGesture
                    }

                    val placed = widgetHit?.let { id ->
                        currentLayout.pages.getOrNull(current() - 1)?.widgets?.firstOrNull { it.id == id }
                    }
                    val widgetBounds = widgetHit?.let { geometry.widgets[it] }
                    if (placed != null && widgetBounds != null) {
                        startWidgetDrag(placed, widgetBounds, start)
                    } else if (folder != null && folderKey != null) {
                        startFolderDrag(folder, folderKey, start)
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
        // Pages stay composed, so that a swipe does not have to build their icons and widgets
        // while it moves. They are added one by one, not all at the start.
        var keptPages by remember { mutableIntStateOf(1) }
        LaunchedEffect(Unit) {
            while (keptPages < 4) {
                delay(900)
                snapshotFlow { pager.isScrollInProgress }.first { !it }
                keptPages++
            }
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = keptPages,
            userScrollEnabled = !drag.isActive,
            // The same page is kept when the lyrics page comes before it, not built again
            key = { it - lead },
        ) { physical ->
            val page = physical - lead
            // Android goes through every part of what is drawn in each frame, on or off the screen. So
            // only the pages that can be seen are drawn, and the ones beside them, to be ready.
            val isNear by remember(physical) {
                derivedStateOf {
                    abs(pager.settledPage - physical) <= 1 ||
                            abs(pager.currentPage + pager.currentPageOffsetFraction - physical) < 1f
                }
            }
            Box(Modifier.fillMaxSize().drawWithContent { if (isNear) drawContent() }) {
            if (page < 0) {
                val active by remember(physical) {
                    derivedStateOf { abs(pager.currentPage + pager.currentPageOffsetFraction - physical) < 1f }
                }
                LyricsHomePage(
                    active = active,
                    bottomPadding = bottomInset + DotsHeight + 20.dp,
                )
            } else if (page == 0) {
                // Ends above the dots and the dock, fading out, so that nothing scrolls behind them
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = reservedOnPage1)
                        .drawWithContent { if (!DrawParts.noPage1) drawContent() }
                        .fadeBottom(FadeHeight)
                ) {
                    homePage(reservedOnPage1)
                }
            } else {
                // Icons wobble only where they can be seen
                val seen by remember(physical) {
                    derivedStateOf { abs(pager.currentPage + pager.currentPageOffsetFraction - physical) < 1f }
                }
                // The pages beside this one follow a moment later, not all in the same frame
                var pageEditMode by remember { mutableStateOf(editMode) }
                LaunchedEffect(editMode, seen) {
                    if (!seen) delay(250L + 120L * (physical % 3))
                    pageEditMode = editMode
                }
                CompositionLocalProvider(
                    LocalWobble provides rememberWobble(seen && pageEditMode && !pickWidget),
                    LocalIsRearranging provides isRearranging,
                ) {
                    Box(Modifier.drawWithContent { if (!DrawParts.noPages) drawContent() }) {
                    AppPage(
                        page = page - 1,
                        layout = layout,
                        apps = apps,
                        editMode = pageEditMode,
                        drag = drag,
                        geometry = geometry,
                        onOpenFolder = { openFolder = it },
                        widgets = widgets,
                        topPadding = insets.calculateTopPadding() + 16.dp,
                        bottomPadding = reserved + if (hasMusic) MiniBarSpace else 0.dp,
                    )
                    }
                }
            }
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
                .padding(bottom = bottomInset + 12.dp)
                // On page 1 the dock slides away and the dots take its place; it comes back with the swipe
                .graphicsLayer {
                    translationY = (1f - dockShown(current(), pager.currentPageOffsetFraction)) * dockSpace
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // On the app pages only: page 1 has the music widget
            val barVisible by remember {
                derivedStateOf { dockShown(current(), pager.currentPageOffsetFraction) > 0.01f }
            }
            if (hasMusic && barVisible) {
                MiniMusicBar(Modifier.graphicsLayer {
                    alpha = if (editMode) 0f else dockShown(current(), pager.currentPageOffsetFraction)
                    // Out of the way of the finger, but kept for afterwards
                    translationX = if (editMode) size.width * 2 else 0f
                })
                Spacer(Modifier.height(MiniBarSpace - 52.dp))
            } else if (hasMusic) {
                Spacer(Modifier.height(MiniBarSpace))
            }
            Box(Modifier.height(DotsHeight), contentAlignment = Alignment.Center) {
                if (editMode && !drag.isActive) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WidgetsButton { pickWidget = true }
                        DoneButton { setEditMode(false) }
                    }
                } else {
                    PageDots(count = pager.pageCount, current = pager.currentPage) {
                        scope.launch { pager.animateScrollToPage(it) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.graphicsLayer { alpha = dockShown(current(), pager.currentPageOffsetFraction) }) {
                CompositionLocalProvider(
                    LocalWobble provides rememberWobble(editMode && !pickWidget),
                    LocalIsRearranging provides isRearranging,
                ) {
                    Dock(layout, apps, drag, geometry, onOpenFolder = { openFolder = it })
                }
            }
        }

        val folderSlot = openFolder
        val folder = folderSlot?.let { layout[it] as? HomeItem.Folder }
        LaunchedEffect(folderSlot, folder == null) {
            // Closes when the folder is gone, for example after its second to last app was moved out
            if (folderSlot != null && folder == null && storedLayout != null) openFolder = null
        }
        // The last folder is kept while it closes
        val motion = remember { FolderMotion() }
        var shownFolder by remember { mutableStateOf<HomeItem.Folder?>(null) }
        if (folder != null && geometry.movingFolder == folderSlot) shownFolder = folder
        val focusManager = LocalFocusManager.current
        LaunchedEffect(folderSlot, folder != null) {
            if (folder != null) {
                if (geometry.movingFolder != folderSlot) motion.snapToIcon()
                shownFolder = folder
                geometry.movingFolder = folderSlot
                motion.open()
            } else if (geometry.movingFolder != null) {
                focusManager.clearFocus()
                motion.close()
                geometry.movingFolder = null
                shownFolder = null
            }
        }
        val movingSlot = geometry.movingFolder
        val shown = shownFolder
        if (movingSlot != null && shown != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(Color.Black, alpha = 0.42f * motion.progress.coerceIn(0f, 1f))
                    }
                    .then(
                        if (folder == null) Modifier else Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { openFolder = null }
                    )
            )
            FolderGrowLayout(
                progress = { motion.progress },
                origin = { geometry.folderIcons[movingSlot] },
                background = { Box(glassModifier(FolderShape)) },
                icon = { FolderIcon(shown, apps, homeIconSize()) },
                content = {
                    FolderPanel(
                        folder = shown,
                        apps = apps,
                        geometry = geometry,
                        order = drag.folderKeys,
                        draggedKey = (drag.source as? DragSource.InFolder)?.key,
                        onRename = { viewModel.renameFolder(movingSlot, it) },
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // While dragging: where to hold to reach the next or previous page
        val dragging = drag.item != null
        val canGoBack = current() > 1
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

        // A moved widget: a glass outline that follows the finger
        val movedWidget = drag.widget
        if (movedWidget != null) {
            val shape = RoundedCornerShape(26.dp)
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (drag.position.x - drag.grab.x).roundToInt(),
                            (drag.position.y - drag.grab.y).roundToInt(),
                        )
                    }
                    .size(with(density) { drag.widgetSize.width.toDp() }, with(density) { drag.widgetSize.height.toDp() })
                    .graphicsLayer { shadowElevation = 12.dp.toPx(); this.shape = shape; clip = false }
                    .then(glassModifier(shape))
                    .border(1.5.dp, Color.White.copy(alpha = 0.6f), shape)
            )
        }

        WidgetPickerSheet(
            expanded = pickWidget,
            onDismiss = { pickWidget = false },
            onWidgetSelected = { widget ->
                pickWidget = false
                val page = (current() - 1).coerceAtLeast(0)
                val cell = geometry.cellSize(page)?.let { with(density) { DpSize(it.width.toDp(), it.height.toDp()) } }
                    ?: DpSize(98.dp, RowHeight)
                val (w, h) = defaultWidgetSize(widget, cell)
                viewModel.addWidget(widget, page, w, h)
                if (current() <= 0) scope.launch { pager.animateScrollToPage(currentLead + 1) }
            },
        )

        // One from the app list is drawn above everything, see HeldAppIcon
        val dragged = drag.item.takeIf { drag.source !is DragSource.AppList }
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

/**
 * Leads back to [page1] when the home button is pressed on the launcher itself, if [onPress] agrees.
 * Coming from another app, the page stays the one that was left.
 */
@Composable
internal fun HomeButtonEffect(pager: PagerState, page1: () -> Int, onPress: () -> Boolean) {
    val currentPage1 by rememberUpdatedState(page1)
    val currentOnPress by rememberUpdatedState(onPress)
    LaunchedEffect(pager) {
        HomeButtonEvents.presses.collectLatest {
            if (!currentOnPress() || it.isFromApp) return@collectLatest
            repeat(3) { _ ->
                try {
                    pager.animateScrollToPage(currentPage1())
                    return@collectLatest
                } catch (e: CancellationException) {
                    // Something else moved the pages. Only this animation ends: without catching it,
                    // the home button would not be listened to again until the launcher restarts.
                    currentCoroutineContext().ensureActive()
                    withFrameNanos { }
                    // The finger took over
                    if (pager.isScrollInProgress) return@collectLatest
                }
            }
        }
    }
}

/** Keeps the page that is shown when the lyrics page comes or goes: [lead] pages come before page 1 */
@Composable
internal fun KeepPageEffect(pager: PagerState, lead: Int, appliedLead: Int, onApplied: (Int) -> Unit) {
    SideEffect {
        val delta = lead - appliedLead
        if (delta == 0) return@SideEffect
        // Before the pages are arranged for this frame: later, the lyrics page would be seen for a
        // moment when the first song begins
        pager.requestScrollToPage(
            (pager.currentPage + delta).coerceAtLeast(0),
            if (pager.currentPage + delta < 0) 0f else pager.currentPageOffsetFraction,
        )
        onApplied(lead)
    }
    // Whatever stops a swipe on its way, such as the lyrics page coming in just then: the pages never
    // stay between two places
    LaunchedEffect(pager) {
        snapshotFlow { !pager.isScrollInProgress && abs(pager.currentPageOffsetFraction) > 0.001f }.collect { isStuck ->
            if (!isStuck) return@collect
            delay(60)
            if (!pager.isScrollInProgress && abs(pager.currentPageOffsetFraction) > 0.001f) {
                try {
                    pager.animateScrollToPage(pager.currentPage)
                } catch (e: CancellationException) {
                    // The finger took over. Only this animation ends, not the watching.
                    currentCoroutineContext().ensureActive()
                }
            }
        }
    }
}

/** Tells [onLyricsShown] how much of the lyrics page is shown, while swiping too */
@Composable
internal fun LyricsShownEffect(
    pager: PagerState,
    lead: () -> Int,
    appliedLead: () -> Int,
    onLyricsShown: (Float) -> Unit,
) {
    val currentOnLyricsShown by rememberUpdatedState(onLyricsShown)
    LaunchedEffect(pager) {
        snapshotFlow {
            lyricsShown(pager.currentPage + pager.currentPageOffsetFraction, lead(), appliedLead())
        }.collect { currentOnLyricsShown(it) }
    }
    DisposableEffect(Unit) { onDispose { currentOnLyricsShown(0f) } }
}

/**
 * How much of the lyrics page is shown, 0 to 1, with the pager at [position]. [lead] is the number
 * of pages before page 1 and [appliedLead] the one the pager has already been moved for.
 */
internal fun lyricsShown(position: Float, lead: Int, appliedLead: Int): Float =
    (minOf(lead, appliedLead) - position).coerceIn(0f, 1f)

/** How far the dock is shown: 0 on page 1, 1 from the first app page on */
private fun dockShown(page: Int, offset: Float): Float = (page + offset).coerceIn(0f, 1f)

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
    geometry.slots.at(position) { it is HomeSlot.Dock || (it is HomeSlot.Cell && it.page == page) }

private fun actionAt(geometry: Geometry, position: Offset): DropAction? = geometry.actions.at(position, margin = 12f)

@Composable
private fun AppPage(
    page: Int,
    layout: HomeLayout,
    apps: Map<String, Application>,
    editMode: Boolean,
    drag: DragState,
    geometry: Geometry,
    onOpenFolder: (HomeSlot) -> Unit,
    widgets: Map<String, Widget>,
    topPadding: Dp,
    bottomPadding: Dp,
) {
    val homePage = layout.pages.getOrNull(page) ?: return
    val cells = homePage.cells
    val shrunk = animateFloatAsState(if (editMode) 1f else 0f, label = "room for the actions")
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding, start = 10.dp, end = 10.dp)
            // The whole page is drawn a little smaller, to make room for the actions above it. With
            // another size, every icon would be laid out again and widgets would load again.
            .graphicsLayer {
                val scale = 1f - ActionsHeight.toPx() / size.height * shrunk.value
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
    ) {
        val cellWidth = maxWidth / HomeColumns
        // Rows share the height down to the dots (or the music bar), so no empty band is left
        val cellHeight = minOf(RowMaxHeight, maxHeight / HomeRows)
        Column(Modifier.onPlaced { geometry.grids[page] = it }) {
            for (row in 0 until HomeRows) {
                Row {
                    for (column in 0 until HomeColumns) {
                        val index = row * HomeColumns + column
                        val slot = HomeSlot.Cell(page, index)
                        if (homePage.isCovered(index)) {
                            Spacer(Modifier.size(cellWidth, cellHeight))
                            continue
                        }
                        Cell(
                            slot = slot,
                            storedItem = cells.getOrNull(index),
                            drag = drag,
                            apps = apps,
                            geometry = geometry,
                            onOpenFolder = onOpenFolder,
                            modifier = Modifier.size(cellWidth, cellHeight),
                        )
                    }
                }
            }
        }
        // Where a moved widget will go
        val target = drag.widgetTarget
        val moved = drag.widget
        if (moved != null && target != null) {
            Box(
                Modifier
                    .offset(cellWidth * target.first, cellHeight * target.second)
                    .size(cellWidth * moved.w, cellHeight * moved.h)
                    .padding(6.dp)
                    .border(BorderStroke(1.5.dp, Color.White.copy(alpha = 0.7f)), RoundedCornerShape(26.dp))
                    .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(26.dp))
            )
        }
        for (placed in homePage.widgets) {
            if (drag.widget?.id == placed.id) continue
            PageWidget(
                placed = placed,
                page = page,
                widget = widgets[placed.id],
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                editMode = editMode,
                geometry = geometry,
            )
        }
    }
}

/** A widget on an app page. While rearranging: a frame to remove it and a handle to resize it. */
@Composable
private fun PageWidget(
    placed: PlacedWidget,
    page: Int,
    widget: Widget?,
    cellWidth: Dp,
    cellHeight: Dp,
    editMode: Boolean,
    geometry: Geometry,
) {
    val viewModel: HomePagesVM = viewModel()
    val density = LocalDensity.current
    // Pixels the handle has been dragged, shown before the new size is saved
    var resize by remember(placed) { mutableStateOf(Offset.Zero) }
    val width = (cellWidth * placed.w + with(density) { resize.x.toDp() }).coerceIn(cellWidth, cellWidth * (HomeColumns - placed.x))
    val height = (cellHeight * placed.h + with(density) { resize.y.toDp() }).coerceIn(cellHeight, cellHeight * (HomeRows - placed.y))
    val shape = RoundedCornerShape(26.dp)
    DisposableEffect(placed.id) {
        onDispose {
            geometry.widgets.remove(placed.id)
            geometry.widgetPages.remove(placed.id)
            geometry.handles.remove(placed.id)
        }
    }
    Box(
        Modifier
            .offset(cellWidth * placed.x, cellHeight * placed.y)
            .size(width, height)
            .padding(6.dp)
            .onPlaced {
                geometry.widgets[placed.id] = it
                geometry.widgetPages[placed.id] = page
            }
    ) {
        if (widget != null) {
            // App widgets take the height they are given; the others are cut to the area
            val sized = if (widget is AppWidget) {
                widget.copy(config = widget.config.copy(height = (height - 12.dp).value.toInt(), width = (width - 12.dp).value.toInt()))
            } else widget
            Box(
                Modifier.fillMaxSize().clip(shape),
                // Lists begin at the top; the others would leave a gap below them only
                contentAlignment = when (widget) {
                    is AppWidget, is CalendarWidget, is AppsWidget, is NotesWidget -> Alignment.TopCenter
                    else -> Alignment.Center
                },
            ) {
                WidgetItem(
                    widget = sized,
                    modifier = Modifier.fillMaxWidth(),
                    onWidgetUpdate = { viewModel.updateWidget(it) },
                    onWidgetRemove = { viewModel.removeWidget(placed.id) },
                    card = false,
                )
            }
        }
        if (editMode) {
            // Takes the touches, so that the widget does not react while rearranging
            Box(
                Modifier
                    .matchParentSize()
                    .border(1.5.dp, Color.White.copy(alpha = 0.55f), shape)
                    .pointerInput(Unit) { detectTapGestures { } }
            )
            val removeLabel = stringResource(R.string.home_remove)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset((-6).dp, (-6).dp)
                    .size(30.dp)
                    .background(Color(0xE61E1E26), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    .clickable { viewModel.removeWidget(placed.id) }
                    .semantics { contentDescription = removeLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.close_20px), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            val resizeLabel = stringResource(R.string.home_resize_widget)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(6.dp, 6.dp)
                    .size(34.dp)
                    .onPlaced { geometry.handles[placed.id] = it }
                    .background(Color.White, CircleShape)
                    .pointerInput(placed) {
                        detectDragGestures(
                            onDrag = { change, amount ->
                                change.consume()
                                resize += amount
                            },
                            onDragEnd = {
                                val w = ((cellWidth * placed.w).toPx() + resize.x) / cellWidth.toPx()
                                val h = ((cellHeight * placed.h).toPx() + resize.y) / cellHeight.toPx()
                                viewModel.resizeWidget(placed.id, w.roundToInt(), h.roundToInt())
                            },
                            onDragCancel = { resize = Offset.Zero },
                        )
                    }
                    .semantics { contentDescription = resizeLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.resize_24px), contentDescription = null, tint = Color(0xFF111114), modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** How many cells a new widget takes: an app widget its own size, the launcher's widgets the full width */
private fun defaultWidgetSize(widget: Widget, cell: DpSize): Pair<Int, Int> = when (widget) {
    is AppWidget -> {
        val w = widget.config.width?.let { ceil(it / cell.width.value).toInt() } ?: HomeColumns
        val h = ceil(widget.config.height / cell.height.value).toInt()
        w.coerceIn(1, HomeColumns) to h.coerceIn(1, HomeRows)
    }
    is CalendarWidget, is AppsWidget -> HomeColumns to 3
    else -> HomeColumns to 2
}

@Composable
private fun Cell(
    slot: HomeSlot,
    /** What is stored here, also while it is being dragged away */
    storedItem: HomeItem?,
    drag: DragState,
    apps: Map<String, Application>,
    geometry: Geometry,
    onOpenFolder: (HomeSlot) -> Unit,
    modifier: Modifier,
    showLabel: Boolean = LocalGridSettings.current.showLabels,
) {
    // Each cell looks for itself: only those that change are drawn anew while the finger moves
    val hidden by remember(slot, drag) { derivedStateOf { drag.hides(slot) } }
    val highlighted by remember(slot, drag) { derivedStateOf { drag.hoverSlot == slot } }
    val joining = highlighted && storedItem != null
    val item = storedItem.takeIf { !hidden }
    val iconSize = homeIconSize()
    val ring by animateFloatAsState(if (highlighted) 1f else 0f, tween(180), label = "ring")
    val isRearranging = LocalIsRearranging.current
    Box(
        modifier
            .onPlaced { geometry.slots[slot] = it }
            // A faint ring where an app could go. Only drawn: with it as a part of its own, all
            // cells would be built again when rearranging starts.
            .drawBehind {
                if (item != null || ring > 0f || !isRearranging()) return@drawBehind
                val middle = center.copy(y = center.y - if (showLabel) 9.dp.toPx() else 0f)
                val radius = (iconSize + 8.dp).toPx() * 0.85f / 2
                drawCircle(Color.White, radius, middle, alpha = 0.06f)
                drawCircle(Color.White, radius, middle, alpha = 0.3f, style = Stroke(1.5.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        if (ring > 0f) {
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
            Box(if (scale == 1f) Modifier else Modifier.scale(scale)) {
                when (item) {
                    is HomeItem.App -> apps[item.key]?.let { AppCell(it, iconSize, showLabel) }
                    is HomeItem.Folder -> FolderCell(
                        item, apps, iconSize, showLabel,
                        onIconPlaced = { geometry.folderIcons[slot] = it },
                        isMoving = geometry.movingFolder == slot,
                    ) { onOpenFolder(slot) }
                }
            }
        }
    }
}

/**
 * Moves the icons of a page while rearranging. [time] runs from 0 to 1 for all of them together, and
 * is null while they stand still. It is only read while drawing, so that starting and stopping does
 * not build a page of icons again.
 */
@Stable
private class WobbleClock {
    var time by mutableStateOf<State<Float>?>(null)
}

private val LocalWobble = staticCompositionLocalOf { WobbleClock() }

@Composable
private fun rememberWobble(on: Boolean): WobbleClock {
    val clock = remember { WobbleClock() }
    val time = if (!on) null else rememberInfiniteTransition(label = "wobble").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WobbleMillis, easing = LinearEasing)),
        label = "time",
    )
    SideEffect { clock.time = time }
    return clock
}

private const val WobbleMillis = 6000

/** The angle of an icon at [time]. The icons differ a little, and all are where they began when it starts again. */
internal fun wobbleAngle(time: Float, seed: Int): Float {
    val swings = 10 + seed.mod(4)
    val start = seed.mod(7) / 7f
    return 1.4f * sin((time * swings + start) * 2f * PI.toFloat())
}

/** A slight wobble while rearranging, so it is clear that apps can be moved */
@Composable
private fun Modifier.wobble(seed: Int): Modifier {
    val clock = LocalWobble.current
    return graphicsLayer { rotationZ = clock.time?.let { wobbleAngle(it.value, seed) } ?: 0f }
}

/** Asked when an app is tapped, so that the icons need not change with it */
private val LocalIsRearranging = staticCompositionLocalOf<() -> Boolean> { { false } }

@Composable
private fun AppCell(
    app: Application,
    iconSize: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    val isRearranging = LocalIsRearranging.current
    val viewModel: HomePagesVM = viewModel()
    val icon by rememberIcon(app, iconSize)
    val badge by rememberBadge(app)
    val context = LocalContext.current
    // Where the icon is, asked for when it is tapped
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val label = app.labelOverride ?: app.label
    Column(
        modifier = modifier
            .wobble(app.key.hashCode())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { if (!isRearranging()) {
                    val bounds = placed[0]?.takeIf { it.isAttached }?.boundsInWindow()?.roundToIntRect()
                    viewModel.launch(app, context, bounds)
                }
            }
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShapedLauncherIcon(
            modifier = Modifier.onPlaced { placed[0] = it },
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
    val smoke = LocalSmokeIcons.current
    Box(
        Modifier
            .asPicture()
            .size(iconSize)
            .background(if (smoke) Color(0xD6060609) else Color.White.copy(alpha = 0.18f), shape)
            .border(1.dp, Color.White.copy(alpha = if (smoke) 0.24f else 0.42f), shape)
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
    showLabel: Boolean,
    onIconPlaced: (LayoutCoordinates) -> Unit,
    isMoving: Boolean,
    onOpen: () -> Unit,
) {
    Column(
        modifier = Modifier
            .wobble(folder.name.hashCode())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpen,
            )
            .semantics { contentDescription = folder.name },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .onPlaced(onIconPlaced)
                .graphicsLayer { alpha = if (isMoving) 0f else 1f }
        ) { FolderIcon(folder, apps, iconSize) }
        if (showLabel) Label(folder.name)
    }
}

/** An open folder: its name, which can be typed over, and its apps */
@Composable
private fun FolderPanel(
    folder: HomeItem.Folder,
    apps: Map<String, Application>,
    geometry: Geometry,
    order: List<String>?,
    draggedKey: String?,
    onRename: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var name by remember(folder.keys.firstOrNull()) { mutableStateOf(folder.name) }
    DisposableEffect(Unit) {
        onDispose {
            // A folder needs a name
            if (name.isBlank()) onRename(DefaultFolderName)
            geometry.folderPanelCoordinates = null
            geometry.folderGridCoordinates = null
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { geometry.folderPanelCoordinates = it }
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
        // After letting go, the new order stays until it has been saved
        var unsaved by remember { mutableStateOf<List<String>?>(null) }
        if (order != null && order != unsaved) unsaved = order
        LaunchedEffect(folder.keys) { unsaved = null }
        val keys = order ?: unsaved?.takeIf { it.toSet() == folder.keys.toSet() } ?: folder.keys
        Box(
            Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState(), enabled = draggedKey == null),
        ) {
            FolderGrid(
                keys = keys,
                cellWidth = 84.dp,
                rowSpacing = 16.dp,
                modifier = Modifier.onPlaced { geometry.folderGridCoordinates = it },
            ) { key ->
                val app = apps[key]
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = if (key == draggedKey) 0f else 1f },
                    contentAlignment = Alignment.Center,
                ) {
                    if (app != null) AppCell(app, iconSize, showLabel = LocalGridSettings.current.showLabels)
                }
            }
        }
    }
}

@Composable
private fun MiniIcon(app: Application, size: Dp) {
    val icon by rememberIcon(app, size)
    MiniAppIcon(size = size, icon = { icon })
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
            .asPicture()
            .width(84.dp)
            .padding(top = 5.dp),
        style = MaterialTheme.typography.bodySmall.copy(
            shadow = if (DrawParts.noShadows) null else Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 6f)
        ),
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun glassModifier(shape: RoundedCornerShape): Modifier {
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
                storedItem = layout.dock.getOrNull(i),
                drag = drag,
                apps = apps,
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
private fun WidgetsButton(onClick: () -> Unit) {
    Row(
        Modifier
            .height(36.dp)
            .background(Color.White.copy(alpha = 0.16f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(R.drawable.widgets_20px), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.home_widgets), color = Color.White, style = MaterialTheme.typography.labelLarge)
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
            .onPlaced { geometry.actions[action] = it }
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
