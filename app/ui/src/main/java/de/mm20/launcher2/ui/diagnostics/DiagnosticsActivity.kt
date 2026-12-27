package de.mm20.launcher2.ui.diagnostics

import coil.imageLoader
import de.mm20.launcher2.icons.IconService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.notifications.NotificationRepository
import de.mm20.launcher2.preferences.WidgetScreenTarget
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.glass.GlassWallpaperStore
import de.mm20.launcher2.ui.launcher.homepages.HomeItem
import de.mm20.launcher2.ui.launcher.homepages.HomeLayoutStore
import de.mm20.launcher2.ui.theme.LauncherTheme
import de.mm20.launcher2.widgets.WidgetRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/** Shows the performance report, to copy and send when the launcher feels slow */
class DiagnosticsActivity : BaseActivity() {
    private val uiSettings: UiSettings by inject()
    private val iconService: IconService by inject()
    private val widgetRepository: WidgetRepository by inject()
    private val notificationRepository: NotificationRepository by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            LauncherTheme {
                var report by remember { mutableStateOf("") }
                val scope = rememberCoroutineScope()
                LaunchedEffect(Unit) {
                    while (true) {
                        report = PerformanceMonitor.report(this@DiagnosticsActivity, details())
                        delay(3000)
                    }
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .safeDrawingPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.diagnostics_title), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.diagnostics_summary), style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { copy(report) }) { Text(stringResource(R.string.diagnostics_copy)) }
                            OutlinedButton(onClick = { share(report) }) { Text(stringResource(R.string.menu_share)) }
                            OutlinedButton(onClick = {
                                PerformanceMonitor.reset()
                                scope.launch { report = PerformanceMonitor.report(this@DiagnosticsActivity, details()) }
                            }) { Text(stringResource(R.string.diagnostics_reset)) }
                        }
                        var rests by remember { mutableStateOf(FullRest.isEnabled(this@DiagnosticsActivity)) }
                        fun rest(on: Boolean) {
                            rests = on
                            FullRest.setEnabled(this@DiagnosticsActivity, on)
                        }
                        Row(
                            Modifier.toggleable(rests, role = Role.Switch, onValueChange = ::rest),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.diagnostics_rest), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.diagnostics_rest_summary), style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = rests, onCheckedChange = null)
                        }
                        Text(
                            text = report,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
    }

    /** Settings and sizes that change how much work the launcher does; no personal content */
    private suspend fun details(): List<Pair<String, String>> {
        val layout = HomeLayoutStore.layout.value
        val items = layout?.pages?.flatMap { it.cells.filterNotNull() }.orEmpty()
        return listOf(
            "Charging animation" to if (uiSettings.chargingAnimation.first() == true) "on" else "off",
            "Closes completely in other apps" to if (FullRest.isEnabled(this)) "yes, ${FullRest.count(this)} times" else "no",
            "Glass wallpaper" to if (GlassWallpaperStore.wallpaper.value != null) "set" else "not set",
            "Kept icons" to "${iconService.cachedBytes / 1048576} MB",
            "Kept covers and other pictures" to "${(imageLoader.memoryCache?.size ?: 0) / 1048576} MB",
            "Kept wallpaper" to "${(GlassWallpaperStore.wallpaper.value?.image?.allocationByteCount ?: 0) / 1048576} MB",
            "Widgets on page 1" to widgetRepository.get(parent = WidgetScreenTarget.Default.id).first().size.toString(),
            "App pages" to (layout?.pages?.size ?: 0).toString(),
            "Apps on pages" to items.sumOf { it.keys.size }.toString(),
            "Folders" to items.count { it is HomeItem.Folder }.toString(),
            "Notifications showing" to notificationRepository.notifications.first().size.toString(),
        )
    }

    private fun copy(report: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Orbl diagnostics", report))
        Toast.makeText(this, R.string.diagnostics_copied, Toast.LENGTH_SHORT).show()
    }

    private fun share(report: String) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
        startActivity(Intent.createChooser(intent, null))
    }

    companion object {
        fun open(context: Context) {
            context.startActivity(Intent(context, DiagnosticsActivity::class.java))
        }
    }
}
