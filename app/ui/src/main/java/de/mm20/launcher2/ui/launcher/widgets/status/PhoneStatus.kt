package de.mm20.launcher2.ui.launcher.widgets.status

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

internal data class BatteryStatus(
    val percent: Int,
    val charging: Boolean,
    val full: Boolean,
    /** In °C */
    val temperature: Int?,
    /** Until it is full while charging, else until it is empty, if Android knows */
    val minutesLeft: Int?,
)

internal enum class NetworkKind { None, Wifi, Mobile, Other }

internal data class PhoneStatus(
    val battery: BatteryStatus? = null,
    val storageUsed: Float? = null,
    val storageFree: Long? = null,
    val memoryUsed: Float? = null,
    val memoryFree: Long? = null,
    val network: NetworkKind = NetworkKind.None,
    /** 0 to 1, if known */
    val signal: Float? = null,
    /** The connected headphones or speaker */
    val bluetoothDevice: String? = null,
    /** Whether the user lets the launcher see screen time and data use */
    val hasUsageAccess: Boolean = false,
    val screenTimeMinutes: Int? = null,
    val mobileDataToday: Long? = null,
)

/** What the phone is doing. Only looks while it is collected, that is while the widget is on screen. */
internal fun phoneStatus(context: Context): Flow<PhoneStatus> {
    val app = context.applicationContext
    return combine(
        battery(app).onStart { emit(null) },
        network(app).onStart { emit(NetworkKind.None to null) },
        bluetoothDevice(app).onStart { emit(null) },
        slowValues(app).onStart { emit(PhoneStatus()) },
    ) { battery, (network, signal), device, slow ->
        slow.copy(battery = battery, network = network, signal = signal, bluetoothDevice = device)
    }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)
}

private fun battery(context: Context): Flow<BatteryStatus?> = callbackFlow {
    val power = context.getSystemService(PowerManager::class.java)
    val manager = context.getSystemService(BatteryManager::class.java)
    fun read(intent: Intent?) {
        intent ?: return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return
        val state = intent.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        val charging = state == BatteryManager.BATTERY_STATUS_CHARGING
        val left = try {
            when {
                charging && Build.VERSION.SDK_INT >= 28 -> manager.computeChargeTimeRemaining().takeIf { it > 0 }?.div(60_000)
                !charging && Build.VERSION.SDK_INT >= 31 -> power.batteryDischargePrediction?.toMinutes()
                else -> null
            }
        } catch (_: Exception) {
            null
        }
        trySend(
            BatteryStatus(
                percent = level * 100 / scale,
                charging = charging,
                full = state == BatteryManager.BATTERY_STATUS_FULL,
                temperature = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0).takeIf { it > 0 }?.let { (it / 10f).roundToInt() },
                minutesLeft = left?.toInt()?.takeIf { it in 1..(14 * 24 * 60) },
            )
        )
    }
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = read(intent)
    }
    read(ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED))
    awaitClose { context.unregisterReceiver(receiver) }
}

private fun network(context: Context): Flow<Pair<NetworkKind, Float?>> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val kind = when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.Wifi
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.Mobile
                else -> NetworkKind.Other
            }
            val strength = if (Build.VERSION.SDK_INT >= 29) capabilities.signalStrength.takeIf { it in -140..-1 } else null
            trySend(kind to strength?.let { signalQuality(it, kind) })
        }

        override fun onLost(network: Network) {
            trySend(NetworkKind.None to null)
        }
    }
    try {
        manager.registerDefaultNetworkCallback(callback)
    } catch (_: RuntimeException) {
        // Android allows only so many listeners
        close()
        return@callbackFlow
    }
    awaitClose { manager.unregisterNetworkCallback(callback) }
}

/** [dbm] in quarters, so that the widget does not change with every small movement */
internal fun signalQuality(dbm: Int, kind: NetworkKind): Float {
    val (weak, strong) = if (kind == NetworkKind.Wifi) -85f to -55f else -115f to -85f
    return (((dbm - weak) / (strong - weak)).coerceIn(0f, 1f) * 4).roundToInt() / 4f
}

private fun bluetoothDevice(context: Context): Flow<String?> = callbackFlow {
    val manager = context.getSystemService(AudioManager::class.java)
    // The name of an audio device can be read without permission to use Bluetooth
    fun read() {
        val device = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    Build.VERSION.SDK_INT >= 31 && (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }
        trySend(device?.productName?.toString()?.takeIf { it.isNotBlank() })
    }
    val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = read()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = read()
    }
    read()
    manager.registerAudioDeviceCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
    awaitClose { manager.unregisterAudioDeviceCallback(callback) }
}

/** What has to be asked for: at once, and then once a minute */
private fun slowValues(context: Context): Flow<PhoneStatus> = flow {
    while (true) {
        var status = PhoneStatus()
        try {
            val storage = context.getSystemService(StorageStatsManager::class.java)
            val total = storage.getTotalBytes(StorageManager.UUID_DEFAULT)
            val free = storage.getFreeBytes(StorageManager.UUID_DEFAULT)
            if (total > 0) status = status.copy(storageUsed = 1f - free / total.toFloat(), storageFree = free)
        } catch (_: Exception) {
        }
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        if (memory.totalMem > 0) {
            status = status.copy(memoryUsed = 1f - memory.availMem / memory.totalMem.toFloat(), memoryFree = memory.availMem)
        }
        if (hasUsageAccess(context)) {
            val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val now = System.currentTimeMillis()
            status = status.copy(
                hasUsageAccess = true,
                screenTimeMinutes = readScreenTime(context, midnight, now),
                mobileDataToday = readMobileData(context, midnight, now),
            )
        }
        emit(status)
        delay(60_000)
    }
}

internal fun hasUsageAccess(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java)
    val mode = if (Build.VERSION.SDK_INT >= 29) {
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    } else {
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

private fun readScreenTime(context: Context, start: Long, now: Long): Int? {
    if (Build.VERSION.SDK_INT < 28) return null
    return try {
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(start, now) ?: return null
        val changes = mutableListOf<Pair<Long, Boolean>>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> changes += event.timeStamp to true
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> changes += event.timeStamp to false
            }
        }
        (screenTime(changes, start, now) / 60_000).toInt()
    } catch (_: Exception) {
        null
    }
}

/** Milliseconds for which the screen was on, from the times it was turned on (true) and off */
internal fun screenTime(changes: List<Pair<Long, Boolean>>, start: Long, now: Long): Long {
    var total = 0L
    // On since before the start, if the first thing that happened is that it was turned off.
    // Without any change it has been on all the time: somebody is looking at the widget.
    var onSince: Long? = if (changes.firstOrNull()?.second != true) start else null
    for ((time, on) in changes.sortedBy { it.first }) {
        if (on) {
            if (onSince == null) onSince = time
        } else {
            onSince?.let { total += (time - it).coerceAtLeast(0) }
            onSince = null
        }
    }
    onSince?.let { total += (now - it).coerceAtLeast(0) }
    return total
}

private fun readMobileData(context: Context, start: Long, now: Long): Long? = try {
    @Suppress("DEPRECATION")
    context.getSystemService(NetworkStatsManager::class.java)
        .querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, start, now)
        ?.let { it.rxBytes + it.txBytes }
} catch (_: Exception) {
    null
}
