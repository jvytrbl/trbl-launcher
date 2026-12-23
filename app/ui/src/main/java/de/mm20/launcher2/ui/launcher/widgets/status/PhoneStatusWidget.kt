package de.mm20.launcher2.ui.launcher.widgets.status

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.launcher.homepages.glassModifier
import kotlin.math.roundToInt

internal enum class StatusLayout { Strip, Square, Dashboard }

/** The bigger the widget, the more it shows */
internal fun statusLayout(width: Dp, height: Dp): StatusLayout = when {
    height < 150.dp -> StatusLayout.Strip
    width < 260.dp -> StatusLayout.Square
    else -> StatusLayout.Dashboard
}

/** @param ownCard whether it stands on the wallpaper and brings its own glass */
@Composable
internal fun PhoneStatusWidget(ownCard: Boolean) {
    val context = LocalContext.current
    val flow = remember(context) { phoneStatus(context) }
    val status by flow.collectAsStateWithLifecycle(PhoneStatus())
    PhoneStatusCard(status, ownCard, onOpen = { context.open(it) })
}

private fun Context.open(action: String) {
    try {
        startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

@Composable
internal fun PhoneStatusCard(status: PhoneStatus, ownCard: Boolean, onOpen: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // On page 1 there is no limit to the height
        val height = if (constraints.hasBoundedHeight) maxHeight else 206.dp
        val width = maxWidth
        val layout = statusLayout(width, height)
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .then(if (ownCard) glassModifier(shape) else Modifier.clip(shape))
        ) {
            CompositionLocalProvider(
                LocalContentColor provides if (ownCard) Color.White else LocalContentColor.current
            ) {
                when (layout) {
                    StatusLayout.Strip -> Strip(status, narrow = width < 260.dp, onOpen)
                    StatusLayout.Square -> Square(status, height, onOpen)
                    StatusLayout.Dashboard -> Dashboard(status, height, onOpen)
                }
            }
        }
    }
}

private const val BatterySettings = Intent.ACTION_POWER_USAGE_SUMMARY

@Composable
private fun Strip(status: PhoneStatus, narrow: Boolean, onOpen: (String) -> Unit) {
    Row(
        Modifier.fillMaxSize().padding(horizontal = if (narrow) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        RingItem(status.battery?.percent?.div(100f), stringResource(R.string.phone_status_battery), percent(status.battery?.percent?.div(100f)), status.battery?.charging == true, narrow) {
            onOpen(BatterySettings)
        }
        RingItem(status.storageUsed, stringResource(R.string.phone_status_storage), percent(status.storageUsed), small = narrow) {
            onOpen(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        }
        if (!narrow) RingItem(status.memoryUsed, stringResource(R.string.phone_status_memory), percent(status.memoryUsed), onClick = null)
    }
}

@Composable
private fun RingItem(value: Float?, label: String, text: String, charging: Boolean = false, small: Boolean = false, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(if (small) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (small) 6.dp else 9.dp),
    ) {
        Ring(value, if (small) 28.dp else 38.dp, if (small) 3.5.dp else 4.dp, charging)
        Column {
            Text(text, fontSize = if (small) 14.sp else 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Caption(label)
        }
    }
}

@Composable
private fun Square(status: PhoneStatus, height: Dp, onOpen: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().clickable { onOpen(BatterySettings) }.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BatteryRing(status, (height * 0.52f).coerceIn(72.dp, 124.dp))
        BatteryTexts(status, Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun Dashboard(status: PhoneStatus, height: Dp, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    fun size(bytes: Long?) = bytes?.let { Formatter.formatShortFileSize(context, it) } ?: "–"
    Row(
        Modifier.fillMaxSize().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier
                .weight(0.36f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .clickable { onOpen(BatterySettings) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BatteryRing(status, (height * 0.46f).coerceIn(72.dp, 124.dp))
            BatteryTexts(status, Modifier.padding(top = 10.dp))
        }
        Column(Modifier.weight(0.64f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
            TileRow {
                Tile(stringResource(R.string.phone_status_storage), stringResource(R.string.phone_status_free, size(status.storageFree)), Modifier.weight(1f), status.storageUsed) {
                    onOpen(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                }
                Tile(stringResource(R.string.phone_status_memory), stringResource(R.string.phone_status_free, size(status.memoryFree)), Modifier.weight(1f), status.memoryUsed)
            }
            TileRow {
                Tile(stringResource(R.string.phone_status_connection), connection(status), Modifier.weight(1f)) {
                    onOpen(Settings.ACTION_WIRELESS_SETTINGS)
                }
                Tile(stringResource(R.string.phone_status_bluetooth), status.bluetoothDevice ?: stringResource(R.string.phone_status_no_device), Modifier.weight(1f)) {
                    onOpen(Settings.ACTION_BLUETOOTH_SETTINGS)
                }
            }
            TileRow {
                val turnOn = stringResource(R.string.phone_status_turn_on)
                val ask: (() -> Unit)? = if (status.hasUsageAccess) null else {
                    { onOpen(Settings.ACTION_USAGE_ACCESS_SETTINGS) }
                }
                Tile(stringResource(R.string.phone_status_screen_time), if (ask != null) turnOn else status.screenTimeMinutes?.let { duration(it) } ?: "–", Modifier.weight(1f), onClick = ask)
                Tile(stringResource(R.string.phone_status_data), if (ask != null) turnOn else size(status.mobileDataToday), Modifier.weight(1f), onClick = ask)
            }
        }
    }
}

@Composable
private fun TileRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier, level: Float? = null, onClick: (() -> Unit)? = null) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Caption(label)
        Text(value, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (level != null) Bar(level)
    }
}

@Composable
private fun Caption(text: String) {
    Text(
        text, fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = LocalContentColor.current.copy(alpha = 0.66f),
    )
}

@Composable
private fun BatteryRing(status: PhoneStatus, size: Dp) {
    val percent = status.battery?.percent
    Box(contentAlignment = Alignment.Center) {
        Ring(percent?.div(100f), size, size * 0.075f, status.battery?.charging == true)
        Text(percent(percent?.div(100f)), fontSize = (size.value * 0.25f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun BatteryTexts(status: PhoneStatus, modifier: Modifier) {
    val battery = status.battery ?: return
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(
                when {
                    battery.full -> R.string.phone_status_full
                    battery.charging -> R.string.phone_status_charging
                    else -> R.string.phone_status_not_charging
                }
            ) + (battery.temperature?.let { " · $it °C" } ?: ""),
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        if (battery.minutesLeft != null && !battery.full) {
            Caption(
                stringResource(
                    if (battery.charging) R.string.phone_status_until_full else R.string.phone_status_left,
                    duration(battery.minutesLeft, rough = !battery.charging),
                )
            )
        }
    }
}

@Composable
private fun connection(status: PhoneStatus): String {
    val name = stringResource(
        when (status.network) {
            NetworkKind.Wifi -> R.string.phone_status_wifi
            NetworkKind.Mobile -> R.string.phone_status_mobile
            NetworkKind.Other -> R.string.phone_status_other_network
            NetworkKind.None -> R.string.phone_status_offline
        }
    )
    val signal = status.signal ?: return name
    return name + " · " + stringResource(
        when {
            signal >= 0.75f -> R.string.phone_status_signal_strong
            signal >= 0.5f -> R.string.phone_status_signal_good
            else -> R.string.phone_status_signal_weak
        }
    )
}

@Composable
private fun duration(minutes: Int, rough: Boolean = false): String = when {
    minutes >= 48 * 60 -> stringResource(R.string.phone_status_days, (minutes / 1440f).roundToInt())
    minutes >= 60 -> stringResource(R.string.phone_status_hours_minutes, minutes / 60, if (rough) minutes % 60 / 15 * 15 else minutes % 60)
    else -> stringResource(R.string.phone_status_minutes, minutes)
}

private fun percent(value: Float?) = value?.let { "${(it * 100).roundToInt()}%" } ?: "–"

/** Low battery and full storage stand out */
private val Alert = Color(0xFFFF8A80)
private val Charging = Color(0xFF9BE7B0)

@Composable
private fun Ring(value: Float?, size: Dp, width: Dp, charging: Boolean) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(size)) {
        val stroke = width.toPx()
        val area = Size(this.size.width - stroke, this.size.height - stroke)
        drawArc(color.copy(alpha = 0.16f), 0f, 360f, false, Offset(stroke / 2, stroke / 2), area, style = Stroke(stroke))
        if (value != null) drawArc(
            if (charging) Charging else color, -90f, 360f * value.coerceIn(0f, 1f), false,
            Offset(stroke / 2, stroke / 2), area, style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun Bar(value: Float) {
    val color = if (value > 0.92f) Alert else LocalContentColor.current
    Canvas(Modifier.padding(top = 4.dp, end = 10.dp).fillMaxWidth().height(4.dp)) {
        val y = size.height / 2
        val start = size.height / 2
        val end = size.width - start
        drawLine(color.copy(alpha = 0.18f), Offset(start, y), Offset(end, y), size.height, StrokeCap.Round)
        drawLine(color, Offset(start, y), Offset(start + (end - start) * value.coerceIn(0f, 1f), y), size.height, StrokeCap.Round)
    }
}

@Composable
internal fun ConfigurePhoneStatusWidget() {
    val context = LocalContext.current
    Column(Modifier.padding(16.dp)) {
        Text(stringResource(R.string.phone_status_usage_info), style = MaterialTheme.typography.bodyMedium)
        if (!hasUsageAccess(context)) {
            TextButton(onClick = { context.open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }) {
                Text(stringResource(R.string.phone_status_turn_on))
            }
        }
    }
}
