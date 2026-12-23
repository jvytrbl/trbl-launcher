package de.mm20.launcher2.ui.launcher.search.apps

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.ui.launcher.search.common.grid.GridItem
import de.mm20.launcher2.ui.locals.LocalGridSettings
import java.text.Normalizer

/** A row of the app list. [letter] is set on the first row of each letter. */
internal data class LetterRow<T>(val letter: String?, val group: String, val items: List<T>)

/** "É" is under E, digits and signs are under # */
internal fun letterOf(label: String): String {
    val first = label.trim().firstOrNull() ?: return "#"
    if (!first.isLetter()) return "#"
    return Normalizer.normalize(first.toString(), Normalizer.Form.NFD).first().uppercase()
}

/** Splits sorted [items] into rows of [columns], with a new row for every letter */
internal fun <T> letterRows(items: List<T>, columns: Int, label: (T) -> String): List<LetterRow<T>> {
    val groups = LinkedHashMap<String, MutableList<T>>()
    for (item in items) groups.getOrPut(letterOf(label(item))) { mutableListOf() }.add(item)
    return groups.flatMap { (letter, members) ->
        members.chunked(columns.coerceAtLeast(1)).mapIndexed { i, row -> LetterRow(letter.takeIf { i == 0 }, letter, row) }
    }
}

internal val Application.shownLabel get() = labelOverride ?: label

private val LetterWidth = 30.dp
internal val LetterRailWidth = 24.dp

internal fun LazyListScope.AppLetterResults(rows: List<LetterRow<Application>>, columns: Int) {
    items(rows.size, key = { "apps-letter-${rows[it].group}-${rows[it].items.first().key}" }, contentType = { "apps-letter" }) {
        val row = rows[it]
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = if (row.letter != null && it > 0) 10.dp else 0.dp, end = LetterRailWidth - 4.dp),
        ) {
            Box(Modifier.width(LetterWidth).padding(top = 16.dp), contentAlignment = Alignment.TopCenter) {
                if (row.letter != null) Text(
                    row.letter, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                )
            }
            for (i in 0 until columns) {
                val app = row.items.getOrNull(i)
                if (app == null) Spacer(Modifier.weight(1f))
                else Box(Modifier.weight(1f)) { GridItem(item = app, showLabels = LocalGridSettings.current.showLabels) }
            }
        }
    }
}

/** The letters along the right edge. Sliding over them jumps to their apps. */
@Composable
internal fun BoxScope.LetterRail(letters: List<String>, modifier: Modifier = Modifier, onLetter: (Int) -> Unit) {
    var active by remember { mutableStateOf<Int?>(null) }
    var last by remember { mutableStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val currentLetters by rememberUpdatedState(letters)
    val currentOnLetter by rememberUpdatedState(onLetter)
    val shown by animateFloatAsState(if (active != null) 1f else 0f, label = "bubble")

    // The letter in large, next to the finger's side
    Box(
        Modifier
            .align(Alignment.Center)
            .graphicsLayer {
                alpha = shown
                scaleX = 0.8f + 0.2f * shown
                scaleY = scaleX
            }
            .size(104.dp)
            .background(Color(0xE6101014), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(letters.getOrNull(active ?: last).orEmpty(), fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }

    val label = letters.joinToString(" ")
    Column(
        modifier
            .align(Alignment.CenterEnd)
            .width(LetterRailWidth + 8.dp)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun select(y: Float) {
                        val count = currentLetters.size
                        if (count == 0) return
                        val index = (y / size.height * count).toInt().coerceIn(0, count - 1)
                        if (index != active) {
                            active = index
                            last = index
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnLetter(index)
                        }
                    }
                    // Before the list and the launcher's own gestures get to see it
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    select(down.position.y)
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            select(change.position.y)
                        }
                    } finally {
                        active = null
                    }
                }
            }
            .padding(start = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        letters.forEachIndexed { i, letter ->
            Box(Modifier.height(if (letters.size > 24) 17.dp else 20.dp).width(LetterRailWidth), contentAlignment = Alignment.Center) {
                Text(
                    letter, fontSize = 11.sp, lineHeight = 12.sp, textAlign = TextAlign.Center,
                    fontWeight = if (i == active) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (i == active) 1f else 0.6f),
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
    }
}
