package com.example.miboxremote

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

class BluetoothHidRemote(
    private val context: Context,
    private val onStatusChanged: (status: String, connectedName: String?) -> Unit
) {
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    val adapter: BluetoothAdapter? = btManager.adapter

    private val prefs = context.getSharedPreferences("mibox_bt_prefs", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val typeExecutor = Executors.newSingleThreadExecutor()

    private var hidDevice: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null
    private var isRegistered = false
    private var proxyRequested = false

    @Volatile
    private var lastKeyboardReport = ByteArray(8)
    @Volatile
    private var lastConsumerReport = ByteArray(2)

    val isConnected: Boolean get() = connectedDevice != null

    fun hasPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun postStatus(status: String, name: String? = safeDeviceName(connectedDevice)) {
        mainHandler.post { onStatusChanged(status, name) }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice?): String? {
        if (device == null || !hasPermissions()) return null
        return try {
            device.name ?: device.address
        } catch (_: SecurityException) {
            device.address
        }
    }

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hidDevice = proxy as BluetoothHidDevice
            registerApp()
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hidDevice = null
            connectedDevice = null
            isRegistered = false
            proxyRequested = false
            postStatus("HID service disconnected", null)
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            isRegistered = registered
            if (registered) {
                if (pluggedDevice != null) {
                    connect(pluggedDevice)
                } else {
                    postStatus("Ready — tap Discoverable or Connect", null)
                    tryAutoConnectLast()
                }
            } else {
                connectedDevice = null
                postStatus("HID unregistered (restart BT if stuck)", null)
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    device?.address?.let { addr ->
                        prefs.edit().putString(KEY_LAST_ADDRESS, addr).apply()
                    }
                    postStatus("Connected", safeDeviceName(device))
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    postStatus("Connecting…", safeDeviceName(device))
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedDevice?.address == device?.address) {
                        connectedDevice = null
                    }
                    postStatus("Disconnected — tap Connect", null)
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            if (device == null || !hasPermissions()) return
            val payload = when (id.toInt()) {
                HidDescriptors.REPORT_ID_KEYBOARD -> lastKeyboardReport
                HidDescriptors.REPORT_ID_CONSUMER -> lastConsumerReport
                else -> ByteArray(0)
            }
            try {
                hidDevice?.replyReport(device, type, id, payload)
            } catch (_: SecurityException) {
            }
        }

        @SuppressLint("MissingPermission")
        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            if (device == null || !hasPermissions()) return
            try {
                hidDevice?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            } catch (_: SecurityException) {
            }
        }
    }

    fun start() {
        val bt = adapter
        if (bt == null) {
            postStatus("No Bluetooth hardware", null)
            return
        }
        if (!hasPermissions()) {
            postStatus("Bluetooth permission required", null)
            return
        }
        if (!bt.isEnabled) {
            postStatus("Bluetooth is off", null)
            return
        }
        if (hidDevice != null) {
            if (!isRegistered) registerApp() else checkExistingConnection()
            return
        }
        if (!proxyRequested) {
            proxyRequested = true
            postStatus("Starting Bluetooth HID…", null)
            val ok = bt.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
            if (!ok) {
                proxyRequested = false
                postStatus("HID profile unavailable on this ROM", null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerApp() {
        val hid = hidDevice ?: return
        if (!hasPermissions()) return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Mi Box Remote",
            "Bluetooth HID Remote & Keyboard",
            "Custom",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            HidDescriptors.REPORT_DESCRIPTOR
        )
        postStatus("Registering HID remote…", null)
        try {
            val ok = hid.registerApp(sdp, null, null, context.mainExecutor, hidCallback)
            if (!ok) {
                postStatus("HID register failed (close other BT remotes)", null)
            }
        } catch (e: SecurityException) {
            postStatus("Permission denied: ${e.message}", null)
        }
    }

    @SuppressLint("MissingPermission")
    private fun checkExistingConnection() {
        val hid = hidDevice ?: return
        if (!hasPermissions()) return
        try {
            val active = hid.getDevicesMatchingConnectionStates(intArrayOf(BluetoothProfile.STATE_CONNECTED))
            if (active.isNotEmpty()) {
                connectedDevice = active.first()
                postStatus("Connected", safeDeviceName(connectedDevice))
            }
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryAutoConnectLast() {
        val savedAddr = prefs.getString(KEY_LAST_ADDRESS, null) ?: return
        val target = getBondedDevices().firstOrNull { it.address == savedAddr } ?: return
        connect(target)
    }

    @SuppressLint("MissingPermission")
    fun getBondedDevices(): List<BluetoothDevice> {
        val bt = adapter ?: return emptyList()
        if (!hasPermissions()) return emptyList()
        return try {
            bt.bondedDevices?.toList()?.sortedBy { safeDeviceName(it) ?: "" } ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) {
        val hid = hidDevice ?: return
        if (!hasPermissions()) return
        try {
            postStatus("Connecting…", safeDeviceName(device))
            hid.connect(device)
        } catch (e: SecurityException) {
            postStatus("Connect failed: ${e.message}", null)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        val hid = hidDevice ?: return
        val dev = connectedDevice ?: return
        if (!hasPermissions()) return
        try {
            hid.disconnect(dev)
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    fun sendConsumerPress(usage: Int): Boolean {
        val hid = hidDevice ?: return false
        val dev = connectedDevice ?: return false
        if (!hasPermissions()) return false
        val report = byteArrayOf((usage and 0xFF).toByte(), ((usage ushr 8) and 0xFF).toByte())
        lastConsumerReport = report
        return try {
            hid.sendReport(dev, HidDescriptors.REPORT_ID_CONSUMER, report)
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun sendConsumerRelease() {
        val hid = hidDevice ?: return
        val dev = connectedDevice ?: return
        if (!hasPermissions()) return
        val report = byteArrayOf(0, 0)
        lastConsumerReport = report
        try {
            hid.sendReport(dev, HidDescriptors.REPORT_ID_CONSUMER, report)
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    fun sendKeyboardKey(modifier: Byte, keyCode: Byte) {
        val hid = hidDevice ?: return
        val dev = connectedDevice ?: return
        if (!hasPermissions()) return
        typeExecutor.execute {
            try {
                val press = byteArrayOf(modifier, 0, keyCode, 0, 0, 0, 0, 0)
                val release = ByteArray(8)
                lastKeyboardReport = press
                hid.sendReport(dev, HidDescriptors.REPORT_ID_KEYBOARD, press)
                Thread.sleep(22)
                lastKeyboardReport = release
                hid.sendReport(dev, HidDescriptors.REPORT_ID_KEYBOARD, release)
                Thread.sleep(16)
            } catch (_: Exception) {
            }
        }
    }

    fun sendText(text: String) {
        if (text.isEmpty() || !isConnected) return
        typeExecutor.execute {
            for (ch in text) {
                val mapped = HidDescriptors.asciiToHid(ch) ?: continue
                val hid = hidDevice ?: break
                val dev = connectedDevice ?: break
                try {
                    val press = byteArrayOf(mapped.first, 0, mapped.second, 0, 0, 0, 0, 0)
                    val release = ByteArray(8)
                    lastKeyboardReport = press
                    @SuppressLint("MissingPermission")
                    hid.sendReport(dev, HidDescriptors.REPORT_ID_KEYBOARD, press)
                    Thread.sleep(22)
                    lastKeyboardReport = release
                    @SuppressLint("MissingPermission")
                    hid.sendReport(dev, HidDescriptors.REPORT_ID_KEYBOARD, release)
                    Thread.sleep(18)
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        typeExecutor.shutdownNow()
        try {
            if (hasPermissions()) {
                hidDevice?.unregisterApp()
            }
        } catch (_: Exception) {
        }
        try {
            hidDevice?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        } catch (_: Exception) {
        }
        hidDevice = null
        connectedDevice = null
        isRegistered = false
        proxyRequested = false
    }

    companion object {
        private const val KEY_LAST_ADDRESS = "last_device_address"
    }
}
