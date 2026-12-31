package com.jvytrbl.lyrics

import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.jvytrbl.lyrics.car.DriveService
import com.jvytrbl.lyrics.music.Music
import com.jvytrbl.lyrics.music.MusicListener
import com.jvytrbl.lyrics.player.GlassButton
import com.jvytrbl.lyrics.player.PlayerActivity
import com.jvytrbl.lyrics.player.glassPanel
import com.jvytrbl.lyrics.widget.NormalWidget
import com.jvytrbl.lyrics.widget.SlimWidget
import com.jvytrbl.lyrics.widget.Widgets

/** What the app icon opens: the one permission, the widgets, and the way to the player */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val transparent = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        enableEdgeToEdge(transparent, transparent)
        super.onCreate(savedInstanceState)
        setContent { LyricsTheme { StartPage() } }
    }
}

@Composable
private fun StartPage() {
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(Music.isAllowed(context)) }
    var isDriving by remember { mutableStateOf(DriveService.isOn(context)) }
    LifecycleResumeEffect(Unit) {
        isAllowed = Music.isAllowed(context)
        Music.connect()
        Widgets.refresh()
        onPauseOrDispose { }
    }
    StartContent(
        isAllowed = isAllowed,
        canAdd = remember { AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true },
        onAllow = { openAccessSettings(context) },
        onAdd = { AppWidgetManager.getInstance(context)?.requestPinAppWidget(ComponentName(context, it), null, null) },
        onOpen = { PlayerActivity.open(context) },
        playing = Music.song.collectAsStateWithLifecycle().value?.let { if (it.artist.isBlank()) it.title else "${it.title} · ${it.artist}" },
        isDriving = isDriving,
        onDriving = { DriveService.turn(context, !isDriving); isDriving = !isDriving },
        onReport = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Orbl Lyrics", Music.report()))
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.start_report_done, Toast.LENGTH_SHORT).show()
        },
    )
}

@Composable
internal fun StartContent(
    isAllowed: Boolean, canAdd: Boolean,
    onAllow: () -> Unit = {}, onAdd: (Class<*>) -> Unit = {}, onOpen: () -> Unit = {},
    playing: String? = null, onReport: () -> Unit = {}, isDriving: Boolean = true, onDriving: (() -> Unit)? = null,
) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            Modifier
                .fillMaxSize().background(Color(0xFF101116)).safeDrawingPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp).widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.start_title), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier)
            Card(R.string.start_access, if (isAllowed) R.string.start_access_done else R.string.start_access_why) {
                if (isAllowed && playing != null) Text(stringResource(R.string.start_playing, playing), style = MaterialTheme.typography.titleMedium)
                if (!isAllowed) GlassButton(stringResource(R.string.start_access_button), onAllow, Modifier.fillMaxWidth(), isMain = true)
            }
            Card(R.string.start_widgets, if (canAdd) R.string.start_widgets_why else R.string.start_add_by_hand) {
                if (canAdd) {
                    GlassButton(stringResource(R.string.start_add_normal), { onAdd(NormalWidget::class.java) }, Modifier.fillMaxWidth(), isMain = isAllowed)
                    GlassButton(stringResource(R.string.start_add_slim), { onAdd(SlimWidget::class.java) }, Modifier.fillMaxWidth())
                }
            }
            if (isAllowed && onDriving != null) Card(R.string.start_car_title, R.string.start_car) {
                GlassButton(stringResource(if (isDriving) R.string.car_drive_on else R.string.car_drive_off), onDriving, Modifier.fillMaxWidth())
            }
            if (isAllowed) GlassButton(stringResource(R.string.start_open), onOpen, Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.start_network), style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(horizontal = 4.dp),
            )
            GlassButton(stringResource(R.string.start_report), onReport)
        }
    }
}

@Composable
private fun Card(title: Int, text: Int, buttons: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().glassPanel(RoundedCornerShape(28.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.85f))
        buttons()
    }
}

private fun openAccessSettings(context: Context) {
    val own = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, MusicListener.component(context).flattenToString()) else null
    for (intent in listOfNotNull(own, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) try {
        return context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
    }
}
