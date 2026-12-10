package com.shyan.dreamin.service

import com.shyan.dreamin.util.logIgnored
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.shyan.dreamin.data.model.AutoEqCatalog
import com.shyan.dreamin.data.model.HeadphoneProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AutoEqManager {

    private val _activeProfile = MutableStateFlow<HeadphoneProfile?>(null)
    val activeProfile: StateFlow<HeadphoneProfile?> = _activeProfile.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private var isReceiverRegistered = false

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device = deviceFrom(intent)
                    val deviceName = try { device?.name } catch (_: SecurityException) { null }
                    if (!deviceName.isNullOrBlank()) {
                        _connectedDeviceName.value = deviceName
                        val matched = AutoEqCatalog.findMatchingProfile(deviceName)
                        if (matched != null) {
                            selectProfile(matched)
                        }
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device = deviceFrom(intent)
                    val deviceName = try { device?.name } catch (_: SecurityException) { null }
                    val current = _connectedDeviceName.value
                    // Another Bluetooth device (a watch, a car) dropping must not undo the headphones' EQ.
                    if (deviceName.isNullOrBlank() || current == null || deviceName == current) {
                        _connectedDeviceName.value = null
                        // The headphone curve would color the phone speaker, so go back to the user's preset.
                        if (_activeProfile.value != null) clearProfile()
                    }
                }
            }
        }
    }

    private fun deviceFrom(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    fun init(context: Context) {
        if (!isReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
            try {
                androidx.core.content.ContextCompat.registerReceiver(
                    context,
                    bluetoothReceiver,
                    filter,
                    androidx.core.content.ContextCompat.RECEIVER_EXPORTED
                )
                isReceiverRegistered = true
            } catch (e: Exception) {
                android.util.Log.w("AutoEqManager", "Bluetooth receiver registration failed: ${e.message}")
            }
        }
        detectCurrentAudioOutput(context)
    }

    fun detectCurrentAudioOutput(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.BLUETOOTH_CONNECT
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!hasPermission) return
            }
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                for (dev in devices) {
                    if (dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || 
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    ) {
                        val name = dev.productName?.toString()
                        if (!name.isNullOrBlank()) {
                            _connectedDeviceName.value = name
                            val matched = AutoEqCatalog.findMatchingProfile(name)
                            if (matched != null && _activeProfile.value == null) {
                                selectProfile(matched)
                            }
                            break
                        }
                    }
                }
            }
        } catch (e: Exception) { e.logIgnored("AutoEqManager") }
    }

    fun selectProfile(profile: HeadphoneProfile?) {
        _activeProfile.value = profile
        AudioFxManager.applyAutoEqProfile(profile)
    }

    fun clearProfile() {
        _activeProfile.value = null
        AudioFxManager.applyAutoEqProfile(null)
    }
}
