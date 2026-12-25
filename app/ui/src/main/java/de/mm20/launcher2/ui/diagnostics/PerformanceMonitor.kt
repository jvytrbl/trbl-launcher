package de.mm20.launcher2.ui.diagnostics

import de.mm20.launcher2.ui.glass.GlassStyle
import android.os.Looper
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.FrameMetrics
import android.view.Window
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Records how smooth the launcher is, to find out what makes it slow. Only numbers are kept:
 * no app names, notification contents or typed text.
 *
 * Frame times are measured by Android after each frame is drawn, on a thread of their own, so
 * that measuring costs the main thread nothing.
 */
object PerformanceMonitor {
    /** Where the user is on the home screen, set by the home pages */
    @Volatile
    var homeScene: String = "Home: page 1"

    /** Whether the search and app list is open */
    @Volatile
    var isSearchOpen = false

    private val scene get() = if (isSearchOpen) "Search and app list" else homeScene

    /** Windows that always count as one screen, such as the music player's */
    private val fixedScenes = mutableMapOf<Int, String>()

    private val thread by lazy { HandlerThread("PerformanceMonitor").apply { start() } }
    private val handler by lazy { Handler(thread.looper) }
    private val lock = Any()

    private var startedAt = SystemClock.elapsedRealtime()
    private var startCpu = Process.getElapsedCpuTime()
    private val scenes = linkedMapOf<String, SceneStats>()
    private val minutes = ArrayDeque<MinuteStats>()
    private var currentMinute: MinuteStats? = null
    private val searches = ArrayDeque<Long>()
    private var lastKeystroke = 0L
    private var pendingKeystroke = 0L
    private var notificationUpdates = 0

    /** Processor time of each thread when recording started, by thread id, in clock ticks */
    private var threadBaseline: Map<String, Long> = emptyMap()

    /** Name and processor time in clock ticks of each of the launcher's threads */
    private fun threadTimes(): Map<String, Pair<String, Long>> {
        val tasks = File("/proc/self/task").listFiles() ?: return emptyMap()
        return tasks.mapNotNull { task ->
            try {
                val stat = File(task, "stat").readText()
                // The name is in parentheses and may contain spaces
                val name = stat.substring(stat.indexOf('(') + 1, stat.lastIndexOf(')'))
                val fields = stat.substring(stat.lastIndexOf(')') + 2).split(' ')
                // utime and stime are fields 14 and 15 of the whole line
                val ticks = fields[11].toLong() + fields[12].toLong()
                task.name to (name to ticks)
            } catch (_: Exception) {
                null
            }
        }.toMap()
    }

    private fun takeThreadBaseline() {
        threadBaseline = threadTimes().mapValues { it.value.second }
    }
    private var attached = mutableSetOf<Int>()

    /** How long the screen shows each frame, from the display's refresh rate */
    @Volatile
    private var frameBudgetNanos = 16_666_667L

    private class SceneStats {
        var frames = 0L
        var slow = 0L
        var frozen = 0L
        val recent = LongArray(4000)
        var recentCount = 0
        var recentNext = 0
        var worst = 0L

        fun add(nanos: Long, budget: Long) {
            frames++
            if (nanos > budget * 3 / 2) slow++
            if (nanos > 700_000_000L) frozen++
            if (nanos > worst) worst = nanos
            recent[recentNext] = nanos
            recentNext = (recentNext + 1) % recent.size
            if (recentCount < recent.size) recentCount++
        }

        fun percentile(p: Double): Long {
            if (recentCount == 0) return 0
            val sorted = recent.copyOf(recentCount).sorted()
            return sorted[((sorted.size - 1) * p).roundToInt()]
        }
    }

    /** One of the slowest frames, and what its time went to */
    internal class SlowFrame(val scene: String, val at: Long, val total: Long, val parts: List<Pair<String, Long>>) {
        /** The two parts that took longest, such as "building 180 ms, drawing 20 ms" */
        fun reason() = parts.sortedByDescending { it.second }.take(2).filter { it.second >= 1_000_000 }
            .joinToString { (name, nanos) -> "$name ${nanos / 1_000_000} ms" }
    }

    private val slowest = mutableListOf<SlowFrame>()

    /** For each screen, how long the parts of its frames took in total, and the number of frames */
    private val partsByScene = linkedMapOf<String, Pair<LongArray, IntArray>>()

    /** Keeps the slowest frames only */
    internal fun addSlowFrame(frame: SlowFrame) {
        slowest += frame
        if (slowest.size > 15) slowest.remove(slowest.minBy { it.total })
    }

    private val frameParts = listOf(
        "waiting for other work" to FrameMetrics.UNKNOWN_DELAY_DURATION,
        "touch" to FrameMetrics.INPUT_HANDLING_DURATION,
        "building" to FrameMetrics.ANIMATION_DURATION,
        "arranging" to FrameMetrics.LAYOUT_MEASURE_DURATION,
        "drawing" to FrameMetrics.DRAW_DURATION,
        "sending pictures" to FrameMetrics.SYNC_DURATION,
        "graphics commands" to FrameMetrics.COMMAND_ISSUE_DURATION,
        "handing over" to FrameMetrics.SWAP_BUFFERS_DURATION,
    )

    /**
     * How much of the launcher's code Android has translated ahead of time. The rest is translated
     * while it is used for the first time, which is felt as short stops.
     */
    private fun preparedCode(context: Context): String = try {
        val app = File(context.applicationInfo.sourceDir)
        // Apps may not look into the folder, only at a file whose name they know
        val cpu = when (Build.SUPPORTED_ABIS.first()) {
            "arm64-v8a" -> "arm64"
            "armeabi-v7a" -> "arm"
            else -> Build.SUPPORTED_ABIS.first()
        }
        val size = File(app.parentFile, "oat/$cpu/base.odex").length()
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val hours = (System.currentTimeMillis() - installed) / 3_600_000
        (if (size > 1_000_000) "yes, ${size / 1048576} MB" else if (size == 0L) "unknown" else "no (${size / 1024} KB)") + ", installed $hours h ago"
    } catch (_: Exception) {
        "unknown"
    }

    private class MinuteStats(val minute: Long) {
        var frames = 0

        /** Frames drawn although nobody has touched the screen for a while */
        var untouched = 0
        var slow = 0
        var heapMb = 0f
        var pssMb = 0f
        var cpuMs = 0L
        var notifications = 0
        var keystrokes = 0

        /** How fast the whole phone was, also while the launcher was not on screen */
        var speed: PhoneSpeed? = null

        /** The thread that used the most processor time since the last sample, and how much */
        var busiest = ""
    }

    /** Work of the launcher's own on the main thread, by name: how often, how long in total, and the longest */
    private val jobs = linkedMapOf<String, LongArray>()

    /** Measures [work], which stops everything that moves while it runs */
    internal fun <T> timed(name: String, work: () -> T): T {
        val start = System.nanoTime()
        try {
            return work()
        } finally {
            val took = System.nanoTime() - start
            synchronized(lock) {
                val job = jobs.getOrPut(name) { LongArray(3) }
                job[0]++
                job[1] += took
                if (took > job[2]) job[2] = took
            }
        }
    }

    /** How long ago the screen was touched, in ms */
    internal fun sinceTouch(): Long = SystemClock.elapsedRealtime() - lastTouch

    /** When the launcher came on screen */
    @Volatile
    private var shownAt = 0L

    /** Processor time per thread at the last sample, by thread id */
    private var lastThreads: Map<String, Pair<String, Long>> = emptyMap()

    /** Starts measuring the frames of [activity]'s window. Can be called again; does nothing then. */
    fun attach(activity: Activity, fixedScene: String? = null) {
        val window = activity.window ?: return
        val id = System.identityHashCode(window)
        synchronized(lock) {
            if (!attached.add(id)) return
            if (fixedScene != null) fixedScenes[id] = fixedScene
        }
        val refresh = if (Build.VERSION.SDK_INT >= 30) activity.display?.refreshRate ?: 60f
        else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.refreshRate
        frameBudgetNanos = (1_000_000_000L / refresh.coerceAtLeast(30f)).toLong()
        window.addOnFrameMetricsAvailableListener(listener, handler)
        if (threadBaseline.isEmpty()) takeThreadBaseline()
        scheduleSampling(activity.applicationContext)
    }

    fun detach(activity: Activity) {
        val window = activity.window ?: return
        synchronized(lock) {
            val id = System.identityHashCode(window)
            fixedScenes.remove(id)
            if (!attached.remove(id)) return
        }
        try {
            window.removeOnFrameMetricsAvailableListener(listener)
        } catch (_: IllegalArgumentException) {
        }
    }

    private val listener = Window.OnFrameMetricsAvailableListener { window, metrics, _ ->
        if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
        val nanos = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
        val budget = if (Build.VERSION.SDK_INT >= 31) {
            metrics.getMetric(FrameMetrics.DEADLINE).takeIf { it > 0 } ?: frameBudgetNanos
        } else frameBudgetNanos
        val now = SystemClock.elapsedRealtime()
        if (Build.VERSION.SDK_INT >= 33) GlassStyle.onFrame(metrics.getMetric(FrameMetrics.GPU_DURATION))
        synchronized(lock) {
            // Frames soon after a key press count as typing
            val name = fixedScenes[System.identityHashCode(window)]
                ?: if (now - lastKeystroke < 1200) "Typing in search" else scene
            scenes.getOrPut(name) { SceneStats() }.add(nanos, budget)
            if (now - shownAt < 4000 && isVisible) {
                scenes.getOrPut("First 4 s after coming back (also counted above)") { SceneStats() }.add(nanos, budget)
            }
            minute(now).frames++
            if (now - lastTouch > 4000) {
                minute(now).untouched++
                untouchedByScene[name] = (untouchedByScene[name] ?: 0) + 1
            }
            if (nanos > budget * 3 / 2) minute(now).slow++
            val (sums, counted) = partsByScene.getOrPut(name) { LongArray(frameParts.size + 1) to IntArray(2) }
            frameParts.forEachIndexed { i, (_, id) -> sums[i] += metrics.getMetric(id) }
            counted[0]++
            if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.GPU_DURATION).let {
                // Phones report nonsense for some frames
                if (it in 1..500_000_000L) {
                    sums[frameParts.size] += it
                    counted[1]++
                }
            }
            if (nanos > 30_000_000L) {
                val parts = frameParts.map { (part, id) -> part to metrics.getMetric(id) }
                // Only from Android 12 on
                val graphics = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.GPU_DURATION) else 0L
                addSlowFrame(SlowFrame(name, (now - startedAt) / 1000, nanos, parts + ("graphics chip" to graphics)))
            }
        }
    }

    /** What the main thread was doing when it was stuck, and how often it was seen doing that */
    private val stuckAt = HashMap<String, Int>()

    /** When the main thread last answered, and whether it has been asked again since */
    @Volatile
    private var answered = true
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val answer = Runnable { answered = true }

    /**
     * Looks what the main thread is busy with, when it has not answered for 25 ms. Only while the
     * screen is being touched and shortly after.
     */
    private val watch = object : Runnable {
        override fun run() {
            if (!isVisible || SystemClock.elapsedRealtime() - lastTouch > 2500) {
                watching = false
                return
            }
            if (!answered) {
                val at = describeStack(Looper.getMainLooper().thread.stackTrace)
                if (at != null) synchronized(lock) { if (at in stuckAt || stuckAt.size < 200) stuckAt.merge(at, 1, Int::plus) }
            } else {
                answered = false
                mainHandler.postAtFrontOfQueue(answer)
            }
            handler.postDelayed(this, 25)
        }
    }

    @Volatile
    private var watching = false

    /** The launcher's own function that is running, what it had called, and the step of the frame */
    internal fun describeStack(stack: Array<StackTraceElement>): String? {
        if (stack.isEmpty() || stack.any { it.methodName == "nativePollOnce" }) return null
        fun name(e: StackTraceElement) = e.className.substringAfterLast('.').substringBefore("$$") + "." + e.methodName.substringBefore("\$lambda")
        val own = stack.firstOrNull { it.className.startsWith("de.mm20.") && "diagnostics" !in it.className }
        val step = when {
            stack.any { it.methodName.startsWith("performMeasure") || it.methodName.startsWith("measureAndLayout") } -> "arranging"
            stack.any { it.methodName.contains("ecompose") } -> "building"
            stack.any { it.className.endsWith("RemoteViews") || it.className.endsWith("AppWidgetHostView") } -> "loading a widget"
            stack.any { it.methodName == "draw" || it.methodName == "updateDisplayListIfDirty" } -> "drawing"
            else -> "other"
        }
        return "$step: " + (own?.let { name(it) + " > " } ?: "") + name(stack[0])
    }

    private fun minute(now: Long): MinuteStats {
        val index = (now - startedAt) / 60_000
        val current = currentMinute
        if (current != null && current.minute == index) return current
        val next = MinuteStats(index)
        minutes.addLast(next)
        while (minutes.size > 120) minutes.removeFirst()
        currentMinute = next
        return next
    }

    /** Called for each change of the search text */
    fun onKeystroke() {
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            lastKeystroke = now
            if (pendingKeystroke == 0L) pendingKeystroke = now
            minute(now).keystrokes++
        }
    }

    /** Called when search results for the latest text have been shown */
    fun onSearchResults() {
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            if (pendingKeystroke == 0L) return
            searches.addLast(now - pendingKeystroke)
            while (searches.size > 60) searches.removeFirst()
            pendingKeystroke = 0L
        }
    }

    /** Called when any notification is posted, changed or removed */
    private var lastTouch = 0L
    private val untouchedByScene = mutableMapOf<String, Int>()

    /** Called for every touch and key press in the launcher's windows */
    fun onTouch() {
        lastTouch = SystemClock.elapsedRealtime()
        if (!watching) {
            watching = true
            answered = true
            handler.postDelayed(watch, 25)
        }
    }

    fun onNotificationsChanged() {
        synchronized(lock) {
            notificationUpdates++
            minute(SystemClock.elapsedRealtime()).notifications++
        }
    }

    fun reset() {
        synchronized(lock) {
            startedAt = SystemClock.elapsedRealtime()
            startCpu = Process.getElapsedCpuTime()
            scenes.clear()
            slowest.clear()
            partsByScene.clear()
            stuckAt.clear()
            jobs.clear()
            untouchedByScene.clear()
            minutes.clear()
            currentMinute = null
            searches.clear()
            notificationUpdates = 0
            pendingKeystroke = 0L
        }
        takeThreadBaseline()
    }

    private var sampling = false
    private var samples = 0
    private var lastPss = 0f
    private var lastCpu = 0L

    /** Memory and processor use, once a minute */
    private fun scheduleSampling(context: Context) {
        synchronized(lock) {
            if (sampling) return
            sampling = true
        }
        lastCpu = Process.getElapsedCpuTime()
        lastThreads = threadTimes()
        handler.post(object : Runnable {
            override fun run() {
                val runtime = Runtime.getRuntime()
                val speed = PhoneSpeed.measure(context)
                val heap = (runtime.totalMemory() - runtime.freeMemory()) / 1048576f
                // Android needs long to add this up, so away from the screen only now and then
                if (isVisible || samples % 10 == 0 || lastPss == 0f) lastPss = Debug.getPss() / 1024f
                samples++
                val pss = lastPss
                val cpu = Process.getElapsedCpuTime()
                val threads = threadTimes()
                val top = threads.entries
                    .groupBy({ it.value.first.replace(Regex("[-#:]?\\d+$"), "") }) { (id, value) ->
                        value.second - (lastThreads[id]?.second ?: 0L)
                    }
                    .mapValues { it.value.sum() }
                    .maxByOrNull { it.value }
                lastThreads = threads
                synchronized(lock) {
                    // The sample is about the minute that has just passed, not the one that begins now
                    val now = SystemClock.elapsedRealtime()
                    minute(now)
                    val index = (now - startedAt - 30_000).coerceAtLeast(0) / 60_000
                    val m = minutes.lastOrNull { it.minute <= index } ?: minute(now)
                    // Not right after the start, before the first frame
                    if (m.frames == 0 && now - startedAt > 50_000 && samples % 10 == 1) memoryAway = memoryBreakdown()
                    m.heapMb = heap
                    m.pssMb = pss
                    m.cpuMs = cpu - lastCpu
                    m.speed = speed
                    m.busiest = if (top != null && top.value > 0) "${top.key} ${top.value * 10}" else ""
                }
                lastCpu = cpu
                handler.postDelayed(this, 60_000)
            }
        })
    }

    /** Whether the launcher is on screen */
    internal val isVisible get() = awaySince == 0L

    /** What the memory was used for in the last minute in which the launcher was not on screen */
    private var memoryAway: String? = null

    private fun memoryBreakdown(): String {
        val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        return listOf(
            "pictures and native" to "summary.native-heap", "graphics" to "summary.graphics",
            "Java" to "summary.java-heap", "code" to "summary.code", "other" to "summary.private-other",
            "swapped out" to "summary.total-swap",
        ).joinToString { (name, key) -> "$name ${(info.getMemoryStat(key)?.toIntOrNull() ?: 0) / 1024} MB" }
    }

    private fun accessibility(context: Context): String {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        val running = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val own = running.any { it.resolveInfo.serviceInfo.packageName == context.packageName }
        return "${if (own) "this launcher's is on" else "this launcher's is off"}, ${running.size} on in total"
    }

    /** A plain text report to copy into a chat */
    fun report(context: Context, extra: List<Pair<String, String>>): String = buildString {
        val now = SystemClock.elapsedRealtime()
        val ms = { nanos: Long -> String.format(Locale.US, "%.1f ms", nanos / 1e6) }
        appendLine("# Orbl diagnostics")
        appendLine()
        appendLine("## Device")
        appendLine("- ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("- Display budget per frame: ${ms(frameBudgetNanos)}")
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        appendLine("- Battery: $level%, ${if (plugged) "charging" else "not charging"}")
        val power = context.getSystemService(PowerManager::class.java)
        if (power != null && Build.VERSION.SDK_INT >= 30) {
            val names = listOf("normal", "slightly warm", "warm, slowed down", "hot, slowed down a lot", "critical", "emergency", "shutdown")
            val headroom = power.getThermalHeadroom(0)
            appendLine("- Temperature: ${names.getOrElse(power.currentThermalStatus) { "unknown" }}" +
                    if (headroom.isNaN()) "" else " (${(headroom * 100).roundToInt()}% of the way to being slowed down)")
        }
        appendLine("- Battery saver: ${if (power?.isPowerSaveMode == true) "on" else "off"}")
        val animatorScale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        appendLine("- Animation scale: $animatorScale")
        val am = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        appendLine("- Free memory on the phone: ${memory.availMem / 1048576} MB of ${memory.totalMem / 1048576} MB${if (memory.lowMemory) " (LOW)" else ""}")
        appendLine()
        synchronized(lock) {
            val minutesRunning = (now - startedAt) / 60_000
            val cpu = Process.getElapsedCpuTime() - startCpu
            appendLine("## Launcher")
        appendLine("- Glass: ${if (GlassStyle.isLight) "light" else "full"}${if (GlassStyle.isLightAutomatic) ", turned on by itself" else ""}")
        appendLine("- Graphics chip per frame: ${GlassStyle.graphicsMillis?.let { String.format(Locale.US, "%.1f ms", it) } ?: "not measured yet"}")
        appendLine("- Code prepared ahead: ${preparedCode(context)}")
        appendLine("- Memory now: ${memoryBreakdown()}")
        appendLine("- Memory while in other apps: ${memoryAway ?: "not measured yet"}")
        appendLine("- Accessibility services: ${accessibility(context)}")
            appendLine("- Recording for: $minutesRunning min")
            appendLine("- Process running for: ${(now - Process.getStartElapsedRealtime()) / 60_000} min")
            appendLine("- Processor time used while recording: ${cpu / 1000} s")
            val runtime = Runtime.getRuntime()
            appendLine("- Java memory: ${(runtime.totalMemory() - runtime.freeMemory()) / 1048576} MB used, ${runtime.maxMemory() / 1048576} MB allowed")
            appendLine("- Native memory: ${Debug.getNativeHeapAllocatedSize() / 1048576} MB")
            appendLine("- Threads: ${Thread.activeCount()}")
            appendLine("- Notification updates while recording: $notificationUpdates")
            for ((name, value) in extra) appendLine("- $name: $value")
            appendLine()
            appendLine("## Smoothness by screen")
            appendLine("Slow = longer than 1.5 frames. Frozen = longer than 0.7 s. Times are of the last 4000 frames.")
            appendLine()
            appendLine("| Screen | Frames | Slow | Frozen | Median | 90% | 99% | Worst |")
            appendLine("|---|---|---|---|---|---|---|---|")
            for ((name, s) in scenes) {
                val slowPct = if (s.frames > 0) s.slow * 100.0 / s.frames else 0.0
                appendLine(
                    "| $name | ${s.frames} | ${String.format(Locale.US, "%.1f%%", slowPct)} | ${s.frozen} | " +
                        "${ms(s.percentile(0.5))} | ${ms(s.percentile(0.9))} | ${ms(s.percentile(0.99))} | ${ms(s.worst)} |"
                )
            }
            appendLine()
            appendLine("## Where the time goes (average for each frame, in ms)")
            appendLine("| Screen | " + frameParts.joinToString(" | ") { it.first } + " | graphics chip |")
            appendLine("|---|" + "---|".repeat(frameParts.size + 1))
            for ((name, value) in partsByScene) {
                val (sums, counted) = value
                appendLine("| $name | " + sums.indices.joinToString(" | ") {
                    val frames = if (it == frameParts.size) counted[1] else counted[0]
                    if (frames == 0) "?" else String.format(Locale.US, "%.1f", sums[it] / 1e6 / frames)
                } + " |")
            }
            appendLine()
            appendLine("## Slowest frames")
            if (slowest.isEmpty()) appendLine("- None over 30 ms")
            else {
                appendLine("| At | Screen | Took | Mostly |")
                appendLine("|---|---|---|---|")
                for (f in slowest.sortedBy { it.at }) appendLine("| ${f.at} s | ${f.scene} | ${ms(f.total)} | ${f.reason()} |")
            }
            appendLine()
            appendLine("## What the launcher was busy with when it did not answer for 25 ms")
            if (stuckAt.isEmpty()) appendLine("- Never")
            for ((at, count) in stuckAt.entries.sortedByDescending { it.value }.take(25)) appendLine("- $count × $at")
            appendLine()
            appendLine("## Looking at other apps' widgets")
            if (jobs.isEmpty()) appendLine("- Not needed")
            for ((name, job) in jobs) appendLine("- $name: ${job[0]} times, ${ms(job[1])} in total, longest ${ms(job[2])}")
            appendLine()
            appendLine("## Search")
            if (searches.isEmpty()) appendLine("- No typing recorded yet")
            else {
                val sorted = searches.sorted()
                appendLine("- Key press to results, last ${sorted.size}: median ${sorted[sorted.size / 2]} ms, slowest ${sorted.last()} ms")
            }
            appendLine()
            appendLine("## Frames drawn while nothing was touched for 4 s")
            if (untouchedByScene.isEmpty()) appendLine("- None")
            for ((name, count) in untouchedByScene.entries.sortedByDescending { it.value }) appendLine("- $name: $count")
            appendLine()
            appendLine("## Main thread while in other apps")
            awayReport().forEach { appendLine(it) }
            appendLine()
            appendLine("## Busiest parts (processor time while recording)")
            // Threads with the same name, such as a pool's, are added up
            val byName = threadTimes().entries
                .groupBy({ it.value.first.replace(Regex("[-#:]?\\d+$"), "") }) { (id, value) ->
                    value.second - (threadBaseline[id] ?: 0L)
                }
                .mapValues { it.value.sum() }
                .filter { it.value > 0 }
                .entries.sortedByDescending { it.value }
                .take(10)
            if (byName.isEmpty()) appendLine("- Nothing measured")
            for ((name, ticks) in byName) appendLine("- $name: ${ticks * 10} ms")
            appendLine()
            appendLine("## Phone speed (once a minute, also in other apps)")
            appendLine("Work: the same small calculation each time, longer = the processor is slowed down. Wait: how late Android wakes the launcher up, longer = the phone is busy.")
            appendLine()
            appendLine("| Min | Work | Wait | Heat | Free MB | Launcher on screen |")
            appendLine("|---|---|---|---|---|---|")
            for (m in minutes.toList().takeLast(30)) {
                val s = m.speed ?: continue
                appendLine("| ${m.minute} | ${String.format(Locale.US, "%.1f ms", s.workMs)} | ${String.format(Locale.US, "%.1f ms", s.waitMs)} | ${s.heat?.let { "$it%" } ?: "?"} | ${s.freeMb} | ${if (s.launcherVisible) "yes" else "no"} |")
            }
            appendLine()
            appendLine("## Over time (per minute, newest last)")
            appendLine("A minute with 0 MB was not measured: Android had paused the launcher. The next measured minute's CPU includes it.")
            appendLine()
            appendLine("| Min | Frames | Untouched | Slow | Java MB | Total MB | CPU ms | Busiest (ms) | Notif. | Keys |")
            appendLine("|---|---|---|---|---|---|---|---|---|---|")
            for (m in minutes.toList().takeLast(30)) {
                appendLine(
                    "| ${m.minute} | ${m.frames} | ${m.untouched} | ${m.slow} | ${m.heapMb.roundToInt()} | ${m.pssMb.roundToInt()} | ${m.cpuMs} | ${m.busiest} | ${m.notifications} | ${m.keystrokes} |"
                )
            }
        }
    }

    /** What the main thread did while the launcher was not on screen: time and count by kind of work */
    private val awayWork = HashMap<String, LongArray>()
    private var awaySince = 0L
    private var awayTotal = 0L
    private var workStarted = 0L
    private var work = ""

    /** Called when the launcher comes on screen or goes; it is only watched while it is away */
    fun onVisibleChanged(visible: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (visible) {
            Looper.getMainLooper().setMessageLogging(null)
            if (awaySince > 0) awayTotal += now - awaySince
            awaySince = 0
            shownAt = now
        } else {
            awaySince = now
            workStarted = 0
            Looper.getMainLooper().setMessageLogging { line ->
                if (line.startsWith(">")) {
                    work = line
                    workStarted = SystemClock.currentThreadTimeMillis()
                } else if (workStarted > 0) {
                    val used = SystemClock.currentThreadTimeMillis() - workStarted
                    if (used > 0) synchronized(awayWork) {
                        val entry = awayWork.getOrPut(workName(work)) { LongArray(2) }
                        entry[0] += used
                        entry[1]++
                    }
                }
            }
        }
    }

    /** ">>>>> Dispatching to Handler (a.b.C) {1f} d.e.F$1@2a: 0", without what changes each time */
    internal fun workName(line: String): String {
        val handler = line.substringAfter("Handler (", "").substringBefore(")")
        val callback = line.substringAfter("} ", "").substringBeforeLast(": ").substringBefore("@")
        val what = line.substringAfterLast(": ", "")
        fun short(name: String) = name.split('.').takeLast(2).joinToString(".")
        return short(handler) + if (callback.isNotEmpty() && callback != "null") " / ${short(callback)}" else " #$what"
    }

    private fun awayReport(): List<String> = synchronized(awayWork) {
        val minutes = awayTotal / 60_000f
        if (minutes < 0.2f) return listOf("- Not away long enough yet")
        listOf("- Away for ${String.format(Locale.US, "%.1f", minutes)} min, main thread busy ${awayWork.values.sumOf { it[0] }} ms") +
                awayWork.entries.sortedByDescending { it.value[0] }.take(10).map { "- ${it.key}: ${it.value[0]} ms, ${it.value[1]} times" }
    }
}
