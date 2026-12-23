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
import de.mm20.launcher2.ui.launcher.search.common.SearchableItemVM
import de.mm20.launcher2.ui.launcher.search.listItemViewModel
import de.mm20.launcher2.ui.locals.LocalDimWallpaper
import de.mm20.launcher2.ui.locals.LocalGridSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val DockHeight = 84.dp
private val DotsHeight = 30.dp
private val EdgeWidth = 28.dp
private const val EdgeDelay = 550L

/** Where a dragged item can be dropped, besides a cell or the dock */
private enum class DropAction { Remove, Info, Uninstall }

/** Drag and drop. Positions are relative to the pages' root. */
private class DragState {
    var item by mutableStateOf<HomeItem?>(null)
    var from by mutableStateOf<HomeSlot?>(null)
    var position by mutableStateOf(Offset.Zero)
    var hoverSlot by mutableStateOf<HomeSlot?>(null)
    var hoverAction by mutableStateOf<DropAction?>(null)

    fun clear() {
        item = null; from = null; hoverSlot = null; hoverAction = null
    }
}

/** Where cells, dock slots and drop actions are on screen, to find what is under the finger */
private class Geometry {
    var root: LayoutCoordinates? = null
    val slots = mutableMapOf<HomeSlot, Rect>()
    val actions = mutableMapOf<DropAction, Rect>()

    fun place(coordinates: LayoutCoordinates): Rect? {
        val r = root ?: return null
        if (!r.isAttached || !coordinates.isAttached) return null
        return r.localBoundingBoxOf(coordinates, clipBounds = false)
    }
}

/**
 * The clock and widgets page, followed by pages of apps, with page dots and a dock that stay
 * in place. Hold an app to rearrange: drag it to another cell, the dock, or the actions on top.
 * @param currentPage told which page is shown, 0 for the clock and widgets page
 */
@Composable
internal fun HomePages(
    modifier: Modifier,
    insets: PaddingValues,
    onEditModeChange: (Boolean) -> Unit,
    onPageChange: (Int) -> Unit,
    homePage: @Composable (bottomPadding: Dp) -> Unit,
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
    val drag = remember { DragState() }
    val geometry = remember { Geometry() }

    val currentLayout by rememberUpdatedState(layout)
    val currentApps by rememberUpdatedState(apps)
    val currentOnEditModeChange by rememberUpdatedState(onEditModeChange)

    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect(onPageChange) }

    fun setEditMode(on: Boolean) {
        if (editMode == on) return
        editMode = on
        currentOnEditModeChange(on)
        if (!on) viewModel.removeEmptyPages()
    }
    BackHandler(editMode) { setEditMode(false) }

    // The insets do not always hold the navigation bar
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset = maxOf(insets.calculateBottomPadding(), navigationBar)
    val reserved = bottomInset + DockHeight + DotsHeight + 16.dp

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { geometry.root = it }
            .pointerInput(Unit) {
                val edge = EdgeWidth.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val onAppPage = pager.currentPage > 0
                    val start = down.position
                    val slot = slotAt(geometry, start, pager.currentPage - 1)
                    // Only the app pages and the dock: the clock page has its own long press
                    if (!onAppPage && slot !is HomeSlot.Dock) return@awaitEachGesture

                    // Watches, without taking the touch away from scrolling and clicks, until it is a long press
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
                        if (released && editMode && (slot == null || currentLayout[slot] == null)) {
                            setEditMode(false)
                        }
                        return@awaitEachGesture
                    }

                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    setEditMode(true)
                    val item = slot?.let { currentLayout[it] }
                    if (item != null) {
                        drag.item = item
                        drag.from = slot
                        drag.position = start
                    }
                    var edgeSince = 0L
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        if (drag.item == null) continue
                        drag.position = change.position
                        drag.hoverAction = actionAt(geometry, change.position)
                        drag.hoverSlot = if (drag.hoverAction != null) null
                        else slotAt(geometry, change.position, pager.currentPage - 1)

                        // Held at an edge: the next or previous page, or a new one after the last
                        val atRight = change.position.x > size.width - edge
                        val atLeft = change.position.x < edge
                        if ((atRight || atLeft) && !pager.isScrollInProgress) {
                            if (edgeSince == 0L) edgeSince = change.uptimeMillis
                            else if (change.uptimeMillis - edgeSince > EdgeDelay) {
                                edgeSince = change.uptimeMillis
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
                        } else {
                            edgeSince = 0L
                        }
                    }

                    val dragged = drag.item
                    val from = drag.from
                    if (dragged != null && from != null) {
                        val app = (dragged as? HomeItem.App)?.let { currentApps[it.key] }
                        when (drag.hoverAction) {
                            DropAction.Remove -> viewModel.remove(from)
                            DropAction.Info -> app?.openAppDetails(context)
                            DropAction.Uninstall -> app?.uninstall(context)
                            null -> drag.hoverSlot?.let { viewModel.move(from, it) }
                        }
                    }
                    drag.clear()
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
                homePage(DockHeight + DotsHeight + 16.dp)
            } else {
                AppPage(
                    page = page - 1,
                    layout = layout,
                    apps = apps,
                    editMode = editMode,
                    drag = drag,
                    geometry = geometry,
                    topPadding = insets.calculateTopPadding() + if (editMode) 56.dp else 8.dp,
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
            Dock(layout, apps, editMode, drag, geometry)
        }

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

@Composable
private fun homeIconSize(): Dp = (LocalGridSettings.current.iconSize * 7 / 6).dp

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
    topPadding: Dp,
    bottomPadding: Dp,
) {
    val cells = layout.pages.getOrNull(page)?.cells ?: return
    val top by animateDpAsState(topPadding, label = "top")
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(top = top, bottom = bottomPadding, start = 8.dp, end = 8.dp)
    ) {
        val cellWidth = maxWidth / HomeColumns
        val cellHeight = maxHeight / HomeRows
        Column {
            for (row in 0 until HomeRows) {
                Row {
                    for (column in 0 until HomeColumns) {
                        val index = row * HomeColumns + column
                        val slot = HomeSlot.Cell(page, index)
                        Cell(
                            slot = slot,
                            item = cells[index].takeIf { drag.from != slot },
                            apps = apps,
                            editMode = editMode,
                            highlighted = drag.hoverSlot == slot,
                            geometry = geometry,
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
    geometry: Geometry,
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
            Box(
                Modifier
                    .size(iconSize + 8.dp)
                    .offset(y = if (showLabel) (-9).dp else 0.dp)
                    .scale(0.85f + 0.15f * ring)
                    .background(Color.White.copy(alpha = 0.06f + 0.16f * ring), CircleShape)
                    .border(
                        BorderStroke(1.5.dp, Color.White.copy(alpha = 0.3f + 0.5f * ring)),
                        CircleShape,
                    )
            )
        }
        if (item != null) {
            when (item) {
                is HomeItem.App -> apps[item.key]?.let { AppCell(it, iconSize, editMode, showLabel) }
                is HomeItem.Folder -> FolderCell(item, apps, iconSize, editMode, showLabel)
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
private fun AppCell(app: Application, iconSize: Dp, editMode: Boolean, showLabel: Boolean) {
    val viewModel: SearchableItemVM = listItemViewModel(key = "home-${app.key}")
    val sizePx = iconSize.toPixels()
    LaunchedEffect(app, sizePx) { viewModel.init(app, sizePx.toInt()) }
    val icon by viewModel.icon.collectAsStateWithLifecycle()
    val badge by viewModel.badge.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var bounds by remember { mutableStateOf(androidx.compose.ui.unit.IntRect.Zero) }
    val label = app.labelOverride ?: app.label
    Column(
        modifier = Modifier
            .wobble(editMode, app.key.hashCode())
            .clickable(
                enabled = !editMode,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { viewModel.launch(context, bounds) }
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
private fun FolderCell(
    folder: HomeItem.Folder,
    apps: Map<String, Application>,
    iconSize: Dp,
    editMode: Boolean,
    showLabel: Boolean,
) {
    Column(
        modifier = Modifier.wobble(editMode, folder.name.hashCode()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(iconSize)
                .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(iconSize * 0.36f))
                .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(iconSize * 0.36f))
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
        if (showLabel) Label(folder.name)
    }
}

@Composable
private fun MiniIcon(app: Application, size: Dp) {
    val viewModel: SearchableItemVM = listItemViewModel(key = "home-mini-${app.key}")
    val sizePx = size.toPixels()
    LaunchedEffect(app, sizePx) { viewModel.init(app, sizePx.toInt()) }
    val icon by viewModel.icon.collectAsStateWithLifecycle()
    ShapedLauncherIcon(size = size, icon = { icon })
}

@Composable
private fun ItemIcon(item: HomeItem, apps: Map<String, Application>, size: Dp) {
    when (item) {
        is HomeItem.App -> apps[item.key]?.let { app ->
            val viewModel: SearchableItemVM = listItemViewModel(key = "home-${app.key}")
            val icon by viewModel.icon.collectAsStateWithLifecycle()
            ShapedLauncherIcon(size = size, icon = { icon })
        }

        is HomeItem.Folder -> FolderCell(item, apps, size, editMode = false, showLabel = false)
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
                item = layout.dock.getOrNull(i).takeIf { drag.from != slot },
                apps = apps,
                editMode = editMode,
                highlighted = drag.hoverSlot == slot,
                geometry = geometry,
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
