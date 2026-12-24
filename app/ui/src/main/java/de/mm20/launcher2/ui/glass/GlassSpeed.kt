package de.mm20.launcher2.ui.glass

/**
 * Finds out whether a phone's graphics chip is too slow for the full glass, from how long it takes
 * for each frame. A frame has 16.7 ms on most phones, and less on fast screens.
 */
internal class GlassSpeed(
    private val framesPerRound: Int = 240,
    private val limitNanos: Long = 12_000_000L,
    private val roundsToDecide: Int = 3,
    private val roundsToTrust: Int = 5,
) {
    private val round = LongArray(framesPerRound)
    private var count = 0
    private var slowRounds = 0
    private var fastRounds = 0

    /** Typical time of the last full round, 0 before there is one */
    var medianNanos = 0L
        private set

    /** Fast often enough: a busy moment later on does not change the look any more */
    val isFast get() = fastRounds >= roundsToTrust

    /** Adds a frame. True once the phone has been too slow several rounds in a row. */
    fun add(graphicsNanos: Long): Boolean {
        // Phones report nonsense for some frames
        if (graphicsNanos !in 100_000L..500_000_000L) return false
        round[count++] = graphicsNanos
        if (count < framesPerRound) return false
        count = 0
        medianNanos = round.sorted()[framesPerRound / 2]
        if (medianNanos > limitNanos) slowRounds++ else {
            slowRounds = 0
            fastRounds++
        }
        return !isFast && slowRounds >= roundsToDecide
    }

    /** The phone is slowed down for another reason, such as heat, which says nothing about it */
    fun startOver() {
        count = 0
        slowRounds = 0
    }
}
