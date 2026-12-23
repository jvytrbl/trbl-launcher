package de.mm20.launcher2.ui.launcher.homepages

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val HomeColumns = 4
const val HomeRows = 6
const val HomeCells = HomeColumns * HomeRows
const val DockSize = 5
const val DefaultFolderName = "Folder"

/** Something placed on an app page or in the dock, referenced by the key of its searchable */
@Serializable
sealed interface HomeItem {
    val keys: List<String>

    @Serializable
    @SerialName("app")
    data class App(val key: String) : HomeItem {
        override val keys get() = listOf(key)
    }

    @Serializable
    @SerialName("folder")
    data class Folder(val name: String, override val keys: List<String>) : HomeItem
}

/**
 * A widget on an app page, covering [w] × [h] cells from column [x], row [y].
 * @param id the id of the widget in the widget repository
 */
@Serializable
data class PlacedWidget(val id: String, val x: Int, val y: Int, val w: Int, val h: Int) {
    fun covers(index: Int): Boolean {
        val column = index % HomeColumns
        val row = index / HomeColumns
        return column in x until x + w && row in y until y + h
    }

    fun overlaps(other: PlacedWidget) =
        x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h

    /** Moved and cut so that it lies inside the grid */
    fun fitted(): PlacedWidget {
        val width = w.coerceIn(1, HomeColumns)
        val height = h.coerceIn(1, HomeRows)
        return copy(x = x.coerceIn(0, HomeColumns - width), y = y.coerceIn(0, HomeRows - height), w = width, h = height)
    }
}

@Serializable
data class HomePage(
    val cells: List<HomeItem?> = List(HomeCells) { null },
    val widgets: List<PlacedWidget> = emptyList(),
) {
    fun isCovered(index: Int) = widgets.any { it.covers(index) }
    fun isFree(index: Int) = cells.getOrNull(index) == null && !isCovered(index)
}

/** A place where an item can be: a cell of an app page (pages counted from 0) or a dock slot */
sealed interface HomeSlot {
    data class Cell(val page: Int, val index: Int) : HomeSlot
    data class Dock(val index: Int) : HomeSlot
}

/**
 * The app pages that come after the clock and widgets page, and the dock.
 * @param known keys of the apps seen at the last sync, to tell newly installed apps apart
 */
@Serializable
data class HomeLayout(
    val pages: List<HomePage> = listOf(HomePage()),
    val dock: List<HomeItem?> = List(DockSize) { null },
    val known: Set<String> = emptySet(),
    val seeded: Boolean = false,
) {
    operator fun get(slot: HomeSlot): HomeItem? = when (slot) {
        is HomeSlot.Cell -> pages.getOrNull(slot.page)?.cells?.getOrNull(slot.index)
        is HomeSlot.Dock -> dock.getOrNull(slot.index)
    }

    fun with(slot: HomeSlot, item: HomeItem?): HomeLayout = when (slot) {
        is HomeSlot.Cell -> copy(pages = pages.mapIndexed { p, page ->
            if (p != slot.page) page
            else page.copy(cells = page.cells.mapIndexed { i, c -> if (i == slot.index) item else c })
        })

        is HomeSlot.Dock -> copy(dock = dock.mapIndexed { i, c -> if (i == slot.index) item else c })
    }

    private fun exists(slot: HomeSlot) = when (slot) {
        is HomeSlot.Cell -> slot.page in pages.indices && slot.index in 0 until HomeCells &&
                !pages[slot.page].isCovered(slot.index)
        is HomeSlot.Dock -> slot.index in 0 until DockSize
    }

    /** Moves the item at [from] to [to]. On another item, the two make a folder. */
    fun move(from: HomeSlot, to: HomeSlot): HomeLayout {
        if (from == to || !exists(to)) return this
        val item = this[from] ?: return this
        return remove(from).place(item, to)
    }

    /**
     * Puts [item] at [slot]. If something is there, they join: two apps make a folder named
     * [DefaultFolderName], and an app dropped on a folder goes into it.
     */
    fun place(item: HomeItem, slot: HomeSlot): HomeLayout {
        if (!exists(slot)) return this
        val there = this[slot] ?: return with(slot, item)
        val name = (there as? HomeItem.Folder)?.name ?: (item as? HomeItem.Folder)?.name ?: DefaultFolderName
        val keys = (there.keys + item.keys).distinct()
        return with(slot, if (keys.size == 1) HomeItem.App(keys.single()) else HomeItem.Folder(name, keys))
    }

    /** Takes [key] out of the folder at [folder]. A folder with one app left becomes that app. */
    fun removeFromFolder(folder: HomeSlot, key: String): HomeLayout {
        val item = this[folder] as? HomeItem.Folder ?: return this
        val keys = item.keys - key
        return with(folder, when (keys.size) {
            0 -> null
            1 -> HomeItem.App(keys.single())
            else -> item.copy(keys = keys)
        })
    }

    /** Moves an app out of a folder to [to], or back to the folder's end when [to] is the folder */
    fun moveOutOfFolder(folder: HomeSlot, key: String, to: HomeSlot): HomeLayout {
        if (to == folder || !exists(to)) return this
        return removeFromFolder(folder, key).place(HomeItem.App(key), to)
    }

    /** Puts the apps of the folder at [slot] in the order of [keys]. No app gets lost or added. */
    fun reorderFolder(slot: HomeSlot, keys: List<String>): HomeLayout {
        val item = this[slot] as? HomeItem.Folder ?: return this
        val ordered = keys.distinct().filter { it in item.keys }
        return with(slot, item.copy(keys = ordered + (item.keys - ordered.toSet())))
    }

    fun renameFolder(slot: HomeSlot, name: String): HomeLayout {
        val item = this[slot] as? HomeItem.Folder ?: return this
        return with(slot, item.copy(name = name))
    }

    /** Pages saved with another grid size, repacked in the same order */
    fun withGridSize(): HomeLayout {
        if (pages.all { it.cells.size == HomeCells }) return this
        val items = pages.flatMap { page -> page.cells.filterNotNull() }
        val packed = items.chunked(HomeCells).map { chunk ->
            HomePage(List(HomeCells) { i -> chunk.getOrNull(i) })
        }
        return copy(pages = packed.ifEmpty { listOf(HomePage()) })
    }

    fun remove(slot: HomeSlot): HomeLayout = with(slot, null)

    /** Where the app is, if it is placed anywhere, folders included */
    fun find(key: String): HomeSlot? {
        dock.forEachIndexed { i, item -> if (item != null && key in item.keys) return HomeSlot.Dock(i) }
        pages.forEachIndexed { p, page ->
            page.cells.forEachIndexed { i, item -> if (item != null && key in item.keys) return HomeSlot.Cell(p, i) }
        }
        return null
    }

    fun addPage(): HomeLayout = copy(pages = pages + HomePage())

    /** Puts [key] in the first free cell of the last page, or on a new page if that one is full */
    fun addToEnd(key: String): HomeLayout {
        if (find(key) != null) return this
        return addItemToEnd(HomeItem.App(key))
    }

    private fun addItemToEnd(item: HomeItem): HomeLayout {
        val last = pages.lastOrNull()
        val free = last?.let { page -> (0 until HomeCells).firstOrNull { page.isFree(it) } }
        val layout = if (free == null) addPage() else this
        val page = layout.pages.lastIndex
        val index = (0 until HomeCells).first { layout.pages[page].isFree(it) }
        return layout.with(HomeSlot.Cell(page, index), item)
    }

    /** The page and widget with [id] */
    fun findWidget(id: String): Pair<Int, PlacedWidget>? {
        pages.forEachIndexed { p, page -> page.widgets.firstOrNull { it.id == id }?.let { return p to it } }
        return null
    }

    /**
     * Puts a new widget on [page]: in the first empty area that it fits, or at the top, where
     * the apps it covers move to free cells.
     */
    fun addWidget(page: Int, id: String, w: Int, h: Int): HomeLayout {
        val layout = if (page in pages.indices) this else addPage()
        val p = if (page in pages.indices) page else layout.pages.lastIndex
        val size = PlacedWidget(id, 0, 0, w, h).fitted()
        val target = layout.pages[p]
        for (y in 0..HomeRows - size.h) for (x in 0..HomeColumns - size.w) {
            val candidate = size.copy(x = x, y = y)
            val empty = (0 until HomeCells).none { candidate.covers(it) && target.cells[it] != null }
            if (empty && target.widgets.none { it.overlaps(candidate) }) {
                return layout.withWidgets(p, target.widgets + candidate)
            }
        }
        // No empty area: the first place without other widgets, moving the apps there
        for (y in 0..HomeRows - size.h) for (x in 0..HomeColumns - size.w) {
            val candidate = size.copy(x = x, y = y)
            if (target.widgets.none { it.overlaps(candidate) }) {
                return layout.withWidgets(p, target.widgets + candidate).makeRoom(p)
            }
        }
        // The page is full of widgets: a new page
        return layout.addPage().let { it.withWidgets(it.pages.lastIndex, listOf(size)) }
    }

    /** Moves the widget [id] to column [x], row [y] of [page]. Not onto another widget. */
    fun moveWidget(id: String, page: Int, x: Int, y: Int): HomeLayout {
        val (from, widget) = findWidget(id) ?: return this
        if (page !in pages.indices) return this
        val moved = widget.copy(x = x, y = y).fitted()
        if (pages[page].widgets.any { it.id != id && it.overlaps(moved) }) return this
        val removed = withWidgets(from, pages[from].widgets.filter { it.id != id })
        return removed.withWidgets(page, removed.pages[page].widgets + moved).makeRoom(page)
    }

    /** Changes the size of the widget [id]. Not over another widget. */
    fun resizeWidget(id: String, w: Int, h: Int): HomeLayout {
        val (page, widget) = findWidget(id) ?: return this
        val resized = widget.copy(w = w.coerceIn(1, HomeColumns - widget.x), h = h.coerceIn(1, HomeRows - widget.y))
        if (pages[page].widgets.any { it.id != id && it.overlaps(resized) }) return this
        return withWidgets(page, pages[page].widgets.map { if (it.id == id) resized else it }).makeRoom(page)
    }

    fun removeWidget(id: String): HomeLayout {
        val (page, _) = findWidget(id) ?: return this
        return withWidgets(page, pages[page].widgets.filter { it.id != id })
    }

    private fun withWidgets(page: Int, widgets: List<PlacedWidget>) =
        copy(pages = pages.mapIndexed { p, it -> if (p == page) it.copy(widgets = widgets) else it })

    /** Apps under a widget move to the page's free cells, or to the end when there are none */
    private fun makeRoom(page: Int): HomeLayout {
        val target = pages[page]
        val covered = (0 until HomeCells).filter { target.isCovered(it) && target.cells[it] != null }
        if (covered.isEmpty()) return this
        val displaced = covered.map { target.cells[it]!! }
        var layout = this
        for (i in covered) layout = layout.with(HomeSlot.Cell(page, i), null)
        for (item in displaced) {
            val free = (0 until HomeCells).firstOrNull { layout.pages[page].isFree(it) }
            layout = if (free != null) layout.with(HomeSlot.Cell(page, free), item) else layout.addItemToEnd(item)
        }
        return layout
    }

    /** Removes empty pages, but keeps one */
    fun withoutEmptyPages(): HomeLayout {
        val kept = pages.filter { page -> page.cells.any { it != null } || page.widgets.isNotEmpty() }
        return copy(pages = kept.ifEmpty { listOf(HomePage()) })
    }

    /** Drops apps that are not installed anymore. A folder with one app left becomes that app. */
    fun keepOnly(installed: Set<String>): HomeLayout {
        fun clean(item: HomeItem?): HomeItem? = when (item) {
            null -> null
            is HomeItem.App -> item.takeIf { it.key in installed }
            is HomeItem.Folder -> {
                val keys = item.keys.filter { it in installed }
                when (keys.size) {
                    0 -> null
                    1 -> HomeItem.App(keys.single())
                    else -> item.copy(keys = keys)
                }
            }
        }
        return copy(
            pages = pages.map { page -> page.copy(cells = page.cells.map(::clean)) },
            dock = dock.map(::clean),
        )
    }

    /**
     * Brings the layout up to date with the installed apps.
     * The first time, the dock gets up to five [favorites] and the pages get all other apps, A to Z.
     * Later, newly installed apps go on the last page, as on the Pixel launcher.
     * @param installed every installed app, hidden ones included
     * @param visible the apps that may be placed, sorted by name
     */
    fun sync(installed: Set<String>, visible: List<String>, favorites: List<String>): HomeLayout {
        if (!seeded) {
            val dockKeys = favorites.filter { it in visible }.distinct().take(DockSize)
            val rest = visible.filter { it !in dockKeys }
            val pages = rest.chunked(HomeCells).map { chunk ->
                HomePage(List(HomeCells) { i -> chunk.getOrNull(i)?.let { HomeItem.App(it) } })
            }
            return HomeLayout(
                pages = pages.ifEmpty { listOf(HomePage()) },
                dock = List(DockSize) { i -> dockKeys.getOrNull(i)?.let { HomeItem.App(it) } },
                known = installed,
                seeded = true,
            )
        }
        var layout = keepOnly(installed)
        for (key in visible) {
            if (key !in known) layout = layout.addToEnd(key)
        }
        return layout.copy(known = installed)
    }
}
