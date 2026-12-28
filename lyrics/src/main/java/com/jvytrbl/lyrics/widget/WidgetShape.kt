package com.jvytrbl.lyrics.widget

/** How a widget of some size is arranged, whichever of the two it was added as. Sizes in dp. */
internal data class WidgetShape(
    val kind: Kind,
    /** How large the cover is; 0 if it fills the widget */
    val cover: Int = 0,
    val hasPrevious: Boolean = true,
    val hasNext: Boolean = true,
    val hasNames: Boolean = true,
    /** Between the names and the buttons, which are also a little smaller if there is hardly any */
    val gap: Int = 14,
) {
    enum class Kind { Mini, Slim, Normal, Tall }

    val isTight get() = gap < 14

    companion object {
        /** For the moment in which a widget is stretched: Android chooses from these until its own size is drawn */
        val Steps: List<Pair<Int, Int>> = listOf(
            140 to 50, 200 to 50, 290 to 50, 340 to 50,
            140 to 110, 215 to 124, 290 to 124, 290 to 150, 290 to 180,
            150 to 250, 215 to 270, 290 to 330,
        )

        fun of(width: Int, height: Int): WidgetShape = when {
            // As tall as wide, more or less: the cover above, everything else below
            width >= 150 && height >= 240 && height >= width * 0.75f -> WidgetShape(
                Kind.Tall, cover = minOf(width - 28, height - 28 - TallRest).coerceAtLeast(64), hasPrevious = width >= 200,
            )
            width < 215 && height >= 100 -> WidgetShape(Kind.Mini, hasPrevious = false, hasNext = false)
            height < 124 -> WidgetShape(
                Kind.Slim, cover = (height - 20).coerceIn(30, 72), hasPrevious = width >= 340, hasNext = width >= 215,
                hasNames = width >= 190,
            )
            else -> {
                // The names and the buttons need their room beside it
                val hasThree = width >= 290
                val cover = minOf(height - 28, width - 28 - 16 - (if (hasThree) 172 else 124)).coerceIn(56, 200)
                WidgetShape(Kind.Normal, cover, hasPrevious = hasThree, gap = (height - 124).coerceIn(4, 14))
            }
        }

        /** Names, buttons and the gaps between them */
        private const val TallRest = 133
    }
}
