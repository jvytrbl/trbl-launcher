package com.jvytrbl.lyrics.music

import android.media.session.PlaybackState.CustomAction
import android.support.v4.media.session.PlaybackStateCompat

/** Shuffle or repeat control of a player */
sealed interface PlayMode {
    /** The player's own button. Its icon shows the current state, which is not known otherwise. */
    data class Custom(val action: CustomAction) : PlayMode

    data class Standard(val state: State) : PlayMode

    enum class State { Off, On, One }
}

internal data class StandardPlayModes(
    val shuffle: Int = PlaybackStateCompat.SHUFFLE_MODE_INVALID,
    val repeat: Int = PlaybackStateCompat.REPEAT_MODE_INVALID,
)

internal fun shuffleMode(
    actions: Long,
    customActions: List<CustomAction>,
    modes: StandardPlayModes,
): PlayMode? {
    customActions.findByKeyword("shuffle")?.let { return PlayMode.Custom(it) }
    // Sessions report a mode even if they can't change it
    if (actions and PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE == 0L) return null
    return when (modes.shuffle) {
        PlaybackStateCompat.SHUFFLE_MODE_INVALID -> null
        PlaybackStateCompat.SHUFFLE_MODE_NONE -> PlayMode.Standard(PlayMode.State.Off)
        else -> PlayMode.Standard(PlayMode.State.On)
    }
}

internal fun repeatMode(
    actions: Long,
    customActions: List<CustomAction>,
    modes: StandardPlayModes,
): PlayMode? {
    customActions.findByKeyword("repeat", "loop")?.let { return PlayMode.Custom(it) }
    if (actions and PlaybackStateCompat.ACTION_SET_REPEAT_MODE == 0L) return null
    return when (modes.repeat) {
        PlaybackStateCompat.REPEAT_MODE_INVALID -> null
        PlaybackStateCompat.REPEAT_MODE_NONE -> PlayMode.Standard(PlayMode.State.Off)
        PlaybackStateCompat.REPEAT_MODE_ONE -> PlayMode.Standard(PlayMode.State.One)
        else -> PlayMode.Standard(PlayMode.State.On)
    }
}

/** The action id comes first, because the name is translated */
private fun List<CustomAction>.findByKeyword(vararg keywords: String): CustomAction? {
    fun matches(text: CharSequence?) =
        text != null && keywords.any { text.contains(it, ignoreCase = true) }
    return find { matches(it.action) } ?: find { matches(it.name) }
}
