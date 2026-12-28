package com.jvytrbl.lyrics.music

import android.os.SystemClock

/**
 * @param position position in milliseconds at [updateTime]
 * @param updateTime in the time base of [SystemClock.elapsedRealtime]
 * @param speed 0 if nothing is playing
 */
data class PlaybackClock(val position: Long, val updateTime: Long, val speed: Float) {
    fun currentPosition(now: Long = SystemClock.elapsedRealtime()): Long =
        if (speed == 0f) position else position + ((now - updateTime) * speed).toLong()
}
