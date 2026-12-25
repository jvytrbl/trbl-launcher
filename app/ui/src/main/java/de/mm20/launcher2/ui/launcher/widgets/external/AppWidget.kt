package de.mm20.launcher2.ui.launcher.widgets.external

import de.mm20.launcher2.widgets.TrblwaveWidget
import de.mm20.launcher2.widgets.PhoneStatusWidget
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.ui.launcher.homepages.HomeIconStyle
import android.appwidget.AppWidgetManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import de.mm20.launcher2.widgets.AppWidgetConfig
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import kotlin.math.ceil
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.Banner
import de.mm20.launcher2.ui.launcher.sheets.WidgetPickerSheet
import de.mm20.launcher2.ui.locals.LocalDarkTheme
import de.mm20.launcher2.ui.locals.LocalPreferDarkContentOverWallpaper
import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.CalendarWidget
import de.mm20.launcher2.widgets.MusicWidget
import de.mm20.launcher2.widgets.NotesWidget
import de.mm20.launcher2.widgets.WeatherWidget
import de.mm20.launcher2.widgets.Widget

/** One row of a home screen, as widgets are made for */
private const val RowHeight = 84

/**
 * Width and height to show, in dp; no width for the full one. A new widget has the smallest size its
 * app allows, which is often too narrow, and cuts off what is below. So as long as nobody has chosen a
 * size, it gets the room it would have on a home screen.
 */
internal fun AppWidgetConfig.shownSize(info: AppWidgetProviderInfo, density: Density): Pair<Int?, Int> = with(density) {
    val smallestWidth = info.minWidth.toDp().value.toInt()
    val smallestHeight = info.minHeight.toDp().value.toInt()
    if (width != smallestWidth || height != smallestHeight) return width to height
    val canWiden = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0 || smallestWidth >= 180
    val rows = (if (Build.VERSION.SDK_INT >= 31) info.targetCellHeight else 0).takeIf { it > 0 }
        // Android's own rule for how many rows a widget takes
        ?: ceil((smallestHeight + 30) / 70f).toInt()
    (if (canWiden) null else width) to maxOf(height, rows.coerceIn(1, 5) * RowHeight)
}

@Composable
fun AppWidget(
    widget: AppWidget,
    onWidgetUpdate: (Widget) -> Unit,
    onWidgetRemove: () -> Unit,
) {
    val context = LocalContext.current

    val lightBackground =
        if (widget.config.background) !LocalDarkTheme.current else LocalPreferDarkContentOverWallpaper.current

    val widgetInfo = remember(widget.config.widgetId) {
        AppWidgetManager.getInstance(context)
            .getAppWidgetInfo(widget.config.widgetId)
    }
    if (widgetInfo == null) {
        var replaceWidget by rememberSaveable {
            mutableStateOf(false)
        }
        Banner(
            modifier = Modifier.padding(16.dp),
            text = stringResource(R.string.app_widget_loading_failed),
            icon = R.drawable.warning_24px,
            secondaryAction = {
                OutlinedButton(onClick = onWidgetRemove) {
                    Text(stringResource(R.string.widget_action_remove))
                }
            },
            primaryAction = {
                Button(onClick = { replaceWidget = true }) {
                    Text(stringResource(R.string.widget_action_replace))
                }
            }
        )
        WidgetPickerSheet(
            expanded = replaceWidget,
            onDismiss = { replaceWidget = false },
            onWidgetSelected = {
                val updatedWidget = when (it) {
                    is AppWidget -> widget.copy(
                        config = widget.config.copy(
                            widgetId = it.config.widgetId
                        )
                    )

                    is WeatherWidget -> it.copy(id = widget.id)
                    is MusicWidget -> it.copy(id = widget.id)
                    is CalendarWidget -> it.copy(id = widget.id)
                    is AppsWidget -> it.copy(id = widget.id)
                    is NotesWidget -> it.copy(id = widget.id)
                    is PhoneStatusWidget -> it.copy(id = widget.id)
                    is TrblwaveWidget -> it.copy(id = widget.id)
                }
                onWidgetUpdate(updatedWidget)
                replaceWidget = false
            }
        )
    } else {
        val density = LocalDensity.current
        val (width, height) = remember(widget.config, widgetInfo, density) { widget.config.shownSize(widgetInfo, density) }
        val smoke by HomeIconStyle.smokeWidgets.collectAsStateWithLifecycle()
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AppWidgetHost(
                widgetId = widget.config.widgetId,
                widgetInfo = widgetInfo,
                modifier = Modifier
                    .then(
                        if (width == null) Modifier.fillMaxWidth() else Modifier.width(width.dp)
                    )
                    .height(height.dp),
                borderless = widget.config.borderless,
                useThemeColors = widget.config.themeColors,
                onLightBackground = lightBackground,
                smoke = smoke,
                onWallpaper = LocalWidgetOnWallpaper.current,
            )
        }
    }
}