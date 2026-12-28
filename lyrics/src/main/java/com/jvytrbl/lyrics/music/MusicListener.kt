package com.jvytrbl.lyrics.music

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import com.jvytrbl.lyrics.widget.Widgets

/** Its access is what lets the app see which song is playing. It reads no notifications. */
class MusicListener : NotificationListenerService() {
    override fun onListenerConnected() {
        Music.connect()
        Widgets.refresh()
    }

    override fun onListenerDisconnected() {
        Music.disconnect()
        Widgets.refresh()
    }

    companion object {
        fun component(context: Context) = ComponentName(context, MusicListener::class.java)
    }
}
