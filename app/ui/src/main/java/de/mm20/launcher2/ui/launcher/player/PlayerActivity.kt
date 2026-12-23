package de.mm20.launcher2.ui.launcher.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.diagnostics.PerformanceMonitor
import de.mm20.launcher2.ui.theme.LauncherTheme

class PlayerActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val transparent = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(transparent, transparent)
        super.onCreate(savedInstanceState)
        PerformanceMonitor.attach(this, "Music player")
        setContent {
            LauncherTheme {
                PlayerPage(onClose = { finish() })
            }
        }
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        PerformanceMonitor.onTouch()
        return super.dispatchTouchEvent(event)
    }

    override fun onDestroy() {
        PerformanceMonitor.detach(this)
        super.onDestroy()
    }

    companion object {
        fun open(context: Context) {
            context.startActivity(Intent(context, PlayerActivity::class.java))
        }
    }
}
