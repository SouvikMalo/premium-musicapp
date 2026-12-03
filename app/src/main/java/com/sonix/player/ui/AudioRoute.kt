package com.sonix.player.ui

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonix.player.ui.theme.SonixGreen

/** Where the sound is going right now. */
data class AudioRoute(val kind: Kind, val name: String) {
    enum class Kind { PHONE, BLUETOOTH, WIRED }
}

private val BLUETOOTH_TYPES = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST
)

private val WIRED_TYPES = setOf(
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE
)

@Suppress("DEPRECATION")
private fun readAudioRoute(context: Context): AudioRoute {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

    val bluetooth = outputs.firstOrNull { it.type in BLUETOOTH_TYPES }
    val wired = outputs.firstOrNull { it.type in WIRED_TYPES }

    val bluetoothRoute = bluetooth?.let {
        val name = it.productName?.toString()?.trim().orEmpty()
        AudioRoute(AudioRoute.Kind.BLUETOOTH, name.ifEmpty { "Bluetooth" })
    }
    val wiredRoute = wired?.let { AudioRoute(AudioRoute.Kind.WIRED, "Wired") }

    return when {
        bluetoothRoute != null && wiredRoute == null -> bluetoothRoute
        wiredRoute != null && bluetoothRoute == null -> wiredRoute
        // both connected: Android sends the sound to one of them
        bluetoothRoute != null && wiredRoute != null ->
            if (audio.isBluetoothA2dpOn) bluetoothRoute else wiredRoute
        else -> AudioRoute(AudioRoute.Kind.PHONE, "")
    }
}

/** Keeps itself up to date when a Bluetooth device or earphones are connected or removed. */
@Composable
fun rememberAudioRoute(): AudioRoute {
    val context = LocalContext.current
    var route by remember { mutableStateOf(readAudioRoute(context)) }

    DisposableEffect(context) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                route = readAudioRoute(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                route = readAudioRoute(context)
            }
        }
        audio.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        route = readAudioRoute(context)
        onDispose { audio.unregisterAudioDeviceCallback(callback) }
    }

    return route
}

/**
 * Bottom-left of Now Playing. Not a button: it only shows where the sound goes.
 * Phone speaker: plain devices icon. Bluetooth: green icon + device name.
 * Earphones with a wire: green headphones icon + "Wired".
 */
@Composable
fun AudioRouteIndicator(route: AudioRoute, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(48.dp)
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (route.kind) {
            AudioRoute.Kind.PHONE -> Icon(
                imageVector = Icons.Outlined.Devices,
                contentDescription = "Phone speaker",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )

            AudioRoute.Kind.BLUETOOTH -> {
                Icon(
                    imageVector = Icons.Filled.Bluetooth,
                    contentDescription = "Bluetooth",
                    tint = SonixGreen,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = route.name,
                    color = SonixGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            AudioRoute.Kind.WIRED -> {
                Icon(
                    imageVector = Icons.Filled.Headphones,
                    contentDescription = "Wired headphones",
                    tint = SonixGreen,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = route.name,
                    color = SonixGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}
