package com.example.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.model.ConnectedAudioDevice
import com.example.model.DeviceType

/**
 * Monitors real-time connected audio output devices via AudioManager.registerAudioDeviceCallback.
 * Gracefully handles missing BLUETOOTH_CONNECT permission on Android 12+ by falling back to
 * clean generic labels without crashing.
 */
class AudioDeviceMonitor(
    private val context: Context,
    private val onDeviceChanged: (device: ConnectedAudioDevice, bluetoothPermMissing: Boolean) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isRegistered = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshCurrentDevice()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshCurrentDevice()
        }
    }

    fun start() {
        if (isRegistered) return
        try {
            audioManager?.registerAudioDeviceCallback(callback, mainHandler)
            isRegistered = true
        } catch (_: Throwable) {
        }
        refreshCurrentDevice()
    }

    fun stop() {
        if (!isRegistered) return
        try {
            audioManager?.unregisterAudioDeviceCallback(callback)
        } catch (_: Throwable) {
        }
        isRegistered = false
    }

    fun refreshCurrentDevice() {
        val btMissing = isBluetoothConnectPermissionMissing()
        val device = detectActiveOutputDevice(btMissing)
        onDeviceChanged(device, btMissing)
    }

    private fun isBluetoothConnectPermissionMissing(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) != PackageManager.PERMISSION_GRANTED
        } else {
            false
        }
    }

    private fun detectActiveOutputDevice(btPermMissing: Boolean): ConnectedAudioDevice {
        val outputs = try {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }

        // Priority: Bluetooth A2DP > BLE Audio > USB Audio > Wired Headphones > Phone Speaker
        val btA2dp = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        if (btA2dp != null) {
            val rawName = safeProductName(btA2dp, btPermMissing)
            val label = rawName ?: "Bluetooth Audio"
            return ConnectedAudioDevice(
                id = "bt_${label.lowercase()}",
                name = label,
                type = DeviceType.BLUETOOTH_A2DP,
                isSpeaker = false
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val bleAudio = outputs.firstOrNull { info ->
                info.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        info.type == AudioDeviceInfo.TYPE_BLE_BROADCAST)
            }
            if (bleAudio != null) {
                val rawName = safeProductName(bleAudio, btPermMissing)
                val label = rawName ?: "BLE Audio"
                return ConnectedAudioDevice(
                    id = "ble_${label.lowercase()}",
                    name = label,
                    type = DeviceType.BLE_AUDIO,
                    isSpeaker = false
                )
            }
        }

        val usbAudio = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        if (usbAudio != null) {
            val rawName = safeProductName(usbAudio, allowWithoutBtPerm = true)
            val label = rawName ?: "USB-C Audio"
            return ConnectedAudioDevice(
                id = "usb_${label.lowercase()}",
                name = label,
                type = DeviceType.USB_AUDIO,
                isSpeaker = false
            )
        }

        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }
        if (wired != null) {
            val rawName = safeProductName(wired, allowWithoutBtPerm = true)
            val label = if (rawName != null && !rawName.equals(Build.MODEL, ignoreCase = true)) {
                rawName
            } else {
                "Wired Headphones"
            }
            return ConnectedAudioDevice(
                id = "wired_${label.lowercase()}",
                name = label,
                type = DeviceType.WIRED_HEADSET,
                isSpeaker = false
            )
        }

        return ConnectedAudioDevice.PhoneSpeaker
    }

    private fun safeProductName(
        info: AudioDeviceInfo,
        btPermMissing: Boolean = false,
        allowWithoutBtPerm: Boolean = false
    ): String? {
        if (!allowWithoutBtPerm && btPermMissing) return null
        return try {
            val name = info.productName?.toString()?.trim()
            if (name.isNullOrBlank() || name.equals(Build.MODEL, ignoreCase = true)) {
                null
            } else {
                name
            }
        } catch (_: Throwable) {
            null
        }
    }
}
