package com.jvytrbl.lyrics

import android.app.Application
import com.jvytrbl.lyrics.music.Music
import com.jvytrbl.lyrics.widget.Widgets

class LyricsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Music.start(this)
        Widgets.start(this)
    }
}
