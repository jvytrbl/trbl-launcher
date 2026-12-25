package de.mm20.launcher2.ui.launcher.homepages

import java.io.File

/** Copies of the home pages from before, to go back to them */
internal object HomeLayoutHistory {
    class Entry(val file: File, val time: Long, val layout: HomeLayout)

    private const val DIR = "home_layouts"
    private const val MaxCopies = 12
    private const val Pause = 6 * 60 * 60_000L

    fun newFile(filesDir: File, time: Long): File {
        val dir = File(filesDir, DIR).apply { mkdirs() }
        var name = time
        while (File(dir, "$name.json").exists()) name++
        return File(dir, "$name.json")
    }

    private fun files(filesDir: File) = File(filesDir, DIR).listFiles().orEmpty()
        .filter { it.extension == "json" && it.nameWithoutExtension.toLongOrNull() != null }
        .sortedByDescending { it.nameWithoutExtension.toLong() }

    private fun itemsOf(layout: HomeLayout) =
        layout.pages.sumOf { page -> page.cells.count { it != null } } + layout.dock.count { it != null }

    /** Called before [current], which is saved, is replaced by [next]. Now and then, and always when much gets lost. */
    fun keep(filesDir: File, saved: File, current: HomeLayout, next: HomeLayout, now: Long = System.currentTimeMillis()) {
        if (!saved.exists() || !current.seeded) return
        val last = files(filesDir).firstOrNull()?.nameWithoutExtension?.toLong() ?: 0L
        if (now - last < Pause && itemsOf(current) - itemsOf(next) < 4) return
        saved.copyTo(newFile(filesDir, now), overwrite = true)
        files(filesDir).drop(MaxCopies).forEach { it.delete() }
    }

    /** Newest first; those that cannot be read are left out */
    fun list(filesDir: File, read: (File) -> HomeLayout?): List<Entry> = files(filesDir).mapNotNull { file ->
        val layout = read(file)?.takeIf { it.seeded } ?: return@mapNotNull null
        Entry(file, file.nameWithoutExtension.toLong(), layout)
    }
}
