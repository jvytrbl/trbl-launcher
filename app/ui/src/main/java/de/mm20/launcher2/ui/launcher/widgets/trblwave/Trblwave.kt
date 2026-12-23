package de.mm20.launcher2.ui.launcher.widgets.trblwave

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import de.mm20.launcher2.notifications.NotificationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

internal const val TrblwavePackage = "com.jvytrbl.trblwave"

/** What trblwave says about itself in its notification */
internal data class TrblwaveSound(
    val on: Boolean,
    val sound: String? = null,
    val device: String? = null,
    /** In percent; null without a boost */
    val boost: Int? = null,
    /** Normal is playing for now, in place of [sound] */
    val paused: Boolean = false,
    val canPause: Boolean = false,
)

internal class TrblwaveState(
    val sound: TrblwaveSound,
    val toggle: PendingIntent?,
    val normal: PendingIntent?,
)

/**
 * trblwave's state, null while it shows no notification. trblwave needs no changes for this:
 * everything is in its notification, and its buttons are the buttons of the notification.
 */
internal fun trblwaveState(context: Context, repository: NotificationRepository): Flow<TrblwaveState?> =
    repository.notifications
        .map { list -> list.lastOrNull { it.packageName == TrblwavePackage && it.id == 1 }?.let { it.key to it.postTime } }
        .distinctUntilChanged()
        .mapLatest { shown ->
            val notification = shown?.let { repository.getActiveNotification(it.first) } ?: return@mapLatest null
            val actions = notification.actions.orEmpty()
            val sound = readTrblwave(
                title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                lines = readLines(context, notification),
                buttons = actions.map { it.title?.toString().orEmpty() },
            )
            TrblwaveState(sound, actions.getOrNull(0)?.actionIntent, actions.getOrNull(1)?.actionIntent)
        }
        .flowOn(Dispatchers.Default)

private suspend fun readLines(context: Context, notification: Notification): List<String> {
    val text = notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
        ?: customText(context, notification)
        ?: notification.extras.getCharSequence(Notification.EXTRA_TEXT)
    return text?.toString().orEmpty().lines().filter { it.isNotBlank() }
}

/** With headphones that tell their battery level, the lines are only in a layout of trblwave's own */
@Suppress("DEPRECATION")
private suspend fun customText(context: Context, notification: Notification): CharSequence? {
    val views = notification.bigContentView ?: return null
    return withContext(Dispatchers.Main) {
        try {
            findLines(views.apply(context.applicationContext, FrameLayout(context.applicationContext)))
        } catch (_: Exception) {
            null
        }
    }
}

private fun findLines(view: View): CharSequence? = when (view) {
    is TextView -> view.text?.takeIf { '\n' in it }
    is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findLines(view.getChildAt(it)) }
    else -> null
}

private val PausedSound = Regex("""^Normal \((.+) paused\)$""")

/**
 * [lines] are "Sound: …", "Device: …", "Volume: 60% · Boost: 20%", or in the advanced mode
 * "Preset: …" and others in any order. In other languages, the order of the easy mode is assumed.
 */
internal fun readTrblwave(title: String?, lines: List<String>, buttons: List<String>): TrblwaveSound {
    fun value(line: String?) = line?.split(':', '：', limit = 2)?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() && it != "—" }
    fun named(vararg names: String) = lines.firstOrNull { line -> names.any { line.startsWith("$it:") } }

    val english = named("Sound", "Preset", "Device", "Volume", "Mode") != null
    val sound = value(if (english) named("Sound", "Preset") else lines.getOrNull(0))
    val device = value(if (english) named("Device") else lines.getOrNull(1))
    val volume = if (english) named("Volume") else lines.getOrNull(2)
    val boost = volume?.substringAfter('·', "")?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it > 0 }

    val on = when {
        buttons.firstOrNull().equals("Turn off", ignoreCase = true) -> true
        buttons.firstOrNull().equals("Turn on", ignoreCase = true) -> false
        // The Normal button is only there while it is on
        else -> buttons.size > 1 || title?.endsWith("Online") == true
    }
    val pausedSound = sound?.let { PausedSound.find(it) }?.groupValues?.get(1)
    return TrblwaveSound(
        on = on,
        sound = pausedSound ?: sound,
        device = device,
        boost = boost,
        paused = on && (pausedSound != null || buttons.getOrNull(1) == "Back to my sound"),
        canPause = on && buttons.size > 1,
    )
}
