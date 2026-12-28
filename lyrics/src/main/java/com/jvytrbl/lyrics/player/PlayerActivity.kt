package com.jvytrbl.lyrics.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jvytrbl.lyrics.LyricsTheme
import com.jvytrbl.lyrics.music.Music

class PlayerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val transparent = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(transparent, transparent)
        super.onCreate(savedInstanceState)
        setContent { LyricsTheme { PlayerPage(onClose = { finishAndRemoveTask() }) } }
    }

    override fun onStart() {
        super.onStart()
        Music.connect()
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun open(context: Context) = context.startActivity(intent(context))
    }
}
