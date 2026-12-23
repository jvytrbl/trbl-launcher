package de.mm20.launcher2.ui.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlin.math.roundToInt

/** How fast the whole phone is right now. Tells a slow phone from a slow launcher. */
internal data class PhoneSpeed(
    /** For a calculation that is always the same */
    val workMs: Float,
    /** How much later than asked for Android continues a short sleep */
    val waitMs: Float,
    /** In percent; the phone is slowed down at 100 */
    val heat: Int?,
    val freeMb: Long,
    val launcherVisible: Boolean,
) {
    companion object {
        /** Takes about 30 ms, most of it asleep. Not for the main thread. */
        fun measure(context: Context): PhoneSpeed {
            // The best of a few, so that being interrupted does not count
            val work = (1..3).minOf {
                val start = System.nanoTime()
                calculate()
                System.nanoTime() - start
            }
            val waits = (1..5).map {
                val start = System.nanoTime()
                SystemClock.sleep(3)
                System.nanoTime() - start - 3_000_000
            }
            val headroom = if (Build.VERSION.SDK_INT >= 30) {
                context.getSystemService(PowerManager::class.java)?.getThermalHeadroom(0)?.takeIf { !it.isNaN() }
            } else null
            val memory = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
            return PhoneSpeed(
                workMs = work / 1e6f,
                waitMs = (waits.average() / 1e6).toFloat().coerceAtLeast(0f),
                heat = headroom?.let { (it * 100).roundToInt() },
                freeMb = memory.availMem / 1048576,
                launcherVisible = PerformanceMonitor.isVisible,
            )
        }

        @Volatile
        private var result = 0

        private fun calculate() {
            // Each step needs the one before and cannot be shortened to a formula, which Android's
            // compiler did with a simpler calculation: it then took no time at all
            var x = result or 1
            repeat(1_000_000) {
                x = x xor (x shl 13)
                x = x xor (x ushr 17)
                x = x xor (x shl 5)
            }
            // Kept, or the loop could be left out as useless
            result = x
        }
    }
}
