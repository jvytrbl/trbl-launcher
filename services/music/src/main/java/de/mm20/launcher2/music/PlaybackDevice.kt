package de.mm20.launcher2.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter
import android.media.session.MediaController
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.getSystemService
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/** Where the music is heard. [name] is null if the device has no name of its own. */
data class PlaybackDevice(val type: Type, val name: String? = null) {
    enum class Type { Phone, Headphones, Bluetooth, Speaker, Remote }
}

internal fun playbackDevice(context: Context, controller: MediaController): Flow<PlaybackDevice?> =
    callbackFlow {
        val audioManager = context.getSystemService<AudioManager>()!!
        val mediaRouter = context.getSystemService<MediaRouter>()!!
        val handler = Handler(Looper.getMainLooper())

        fun update() {
            trySend(findPlaybackDevice(audioManager, mediaRouter, controller.playbackInfo))
        }

        val controllerCallback = object : MediaController.Callback() {
            override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = update()
        }
        val deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = update()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) =
                update()
        }
        // Also called when the output is switched between devices that stay connected
        val routeCallback = object : MediaRouter.SimpleCallback() {
            override fun onRouteSelected(
                router: MediaRouter, type: Int, info: MediaRouter.RouteInfo
            ) = update()

            override fun onRouteChanged(router: MediaRouter, info: MediaRouter.RouteInfo) =
                update()
        }

        update()
        controller.registerCallback(controllerCallback, handler)
        audioManager.registerAudioDeviceCallback(deviceCallback, handler)
        mediaRouter.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, routeCallback)
        awaitClose {
            controller.unregisterCallback(controllerCallback)
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
            mediaRouter.removeCallback(routeCallback)
        }
    }
        .conflate()
        .distinctUntilChanged()
        // MediaRouter only works on the main thread
        .flowOn(Dispatchers.Main)

internal fun findPlaybackDevice(
    audioManager: AudioManager,
    mediaRouter: MediaRouter,
    info: MediaController.PlaybackInfo?,
): PlaybackDevice? {
    if (info?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) {
        // Android does not tell other apps the name
        return PlaybackDevice(PlaybackDevice.Type.Remote)
    }
    val route = mediaRouter.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
    if (isAtLeastApiLevel(33)) {
        val attributes = info?.audioAttributes ?: AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        val device = try {
            audioManager.getAudioDevicesForAttributes(attributes).firstOrNull()
        } catch (_: SecurityException) {
            null
        }
        if (device != null) {
            return toPlaybackDevice(device.type, device.productName, route?.name)
        }
    }
    return when (route?.deviceType) {
        null -> null
        MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH ->
            PlaybackDevice(PlaybackDevice.Type.Bluetooth, route.name?.toString())
        MediaRouter.RouteInfo.DEVICE_TYPE_TV, MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER ->
            PlaybackDevice(PlaybackDevice.Type.Speaker, route.name?.toString())
        else -> if (audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .any { toPlaybackDevice(it.type, null, null).type == PlaybackDevice.Type.Headphones }
        ) {
            PlaybackDevice(PlaybackDevice.Type.Headphones)
        } else {
            PlaybackDevice(PlaybackDevice.Type.Phone)
        }
    }
}

internal fun toPlaybackDevice(
    type: Int,
    productName: CharSequence?,
    routeName: CharSequence?,
): PlaybackDevice {
    // Devices without a name report the model of the phone
    val name = productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL }
    return when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE ->
            PlaybackDevice(PlaybackDevice.Type.Phone)

        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET ->
            PlaybackDevice(PlaybackDevice.Type.Headphones)

        AudioDeviceInfo.TYPE_USB_HEADSET ->
            PlaybackDevice(PlaybackDevice.Type.Headphones, name)

        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_HEARING_AID ->
            PlaybackDevice(
                PlaybackDevice.Type.Bluetooth,
                name ?: routeName?.toString()?.takeIf { it.isNotBlank() },
            )

        else -> PlaybackDevice(PlaybackDevice.Type.Speaker, name)
    }
}
