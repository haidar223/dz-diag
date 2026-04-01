package com.example.dz_diag

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper

data class BleDeviceItem(
    val name: String,
    val address: String,
    val rssi: Int,
    val device: BluetoothDevice
)

class BleRepository(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())

    private val adapter by lazy {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        manager.adapter
    }

    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private val seen = linkedSetOf<String>()

    @SuppressLint("MissingPermission")
    fun startScan(
        onDevice: (BleDeviceItem) -> Unit,
        onError: (String) -> Unit,
        scanMs: Long = 12_000L
    ) {
        stopScan()

        val bt = adapter
        if (bt == null) {
            onError("Bluetooth indisponible sur cet appareil.")
            return
        }
        if (!bt.isEnabled) {
            onError("Bluetooth désactivé.")
            return
        }

        val bleScanner = bt.bluetoothLeScanner
        if (bleScanner == null) {
            onError("Scanner BLE indisponible.")
            return
        }

        scanner = bleScanner
        seen.clear()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                publish(result, onDevice)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { publish(it, onDevice) }
            }

            override fun onScanFailed(errorCode: Int) {
                onError("Scan BLE échoué (code $errorCode)")
                stopScan()
            }
        }

        scanCallback = callback

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        bleScanner.startScan(null, settings, callback)
        handler.postDelayed({ stopScan() }, scanMs)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        handler.removeCallbacksAndMessages(null)
        scanCallback?.let { cb ->
            try { scanner?.stopScan(cb) } catch (_: Exception) {}
        }
        scanCallback = null
    }

    private fun publish(
        result: ScanResult,
        onDevice: (BleDeviceItem) -> Unit
    ) {
        val device = result.device ?: return
        val address = device.address ?: return
        if (!seen.add(address)) return

        val name =
            device.name?.takeIf { it.isNotBlank() }
                ?: result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
                ?: "BLE Device"

        onDevice(
            BleDeviceItem(
                name = name,
                address = address,
                rssi = result.rssi,
                device = device
            )
        )
    }
}