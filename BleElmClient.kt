package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  BleElmClient — VERSION CORRIGÉE
//
//  BUG-H CORRIGÉ : lastRxAt était initialisé à 0L.
//  Au premier appel, (System.currentTimeMillis() - lastRxAt) est énorme
//  → interByte timeout déclenché immédiatement → réponse vide retournée.
//  Correction : lastRxAt initialisé à System.currentTimeMillis().
//
//  BUG-I CORRIGÉ : clearIncoming() mettait lastRxAt = currentTimeMillis()
//  APRÈS avoir vidé le buffer → correct. Mais readResponse() testait
//  idleMs AVANT de vérifier si des données sont arrivées.
//  Réorganisation du readResponse pour éviter le timeout prématuré.
// ═══════════════════════════════════════════════════════════════════════════

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import kotlin.coroutines.resume

data class BleUuids(
    val serviceUuid: UUID? = null,
    val writeUuid: UUID? = null,
    val notifyUuid: UUID? = null
)

class BleElmClient {

    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var notifyCharacteristic: BluetoothGattCharacteristic? = null

    private val ioMutex = Mutex()
    private val rxLock = Object()
    private val rxBuffer = StringBuilder()

    // BUG-H CORRIGÉ : initialisé à currentTimeMillis() et non 0L
    @Volatile
    private var lastRxAt: Long = System.currentTimeMillis()

    @Volatile
    var lastInitLog: String = ""
        private set

    val isConnected: Boolean
        get() = gatt != null && writeCharacteristic != null

    companion object {
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
        private val NUS_SERVICE: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        private val NUS_WRITE: UUID   = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        private val NUS_NOTIFY: UUID  = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        private val HM10_SERVICE: UUID = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB")
        private val HM10_CHAR: UUID    = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB")
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(
        context: Context,
        device: BluetoothDevice,
        preferredUuids: BleUuids = BleUuids()
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            close()
            withTimeout(20_000) {
                suspendCancellableCoroutine { cont ->
                    var finished = false
                    fun finish(ok: Boolean) {
                        if (finished) return; finished = true
                        if (cont.isActive) cont.resume(ok)
                    }

                    val callback = object : BluetoothGattCallback() {
                        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                            if (status != BluetoothGatt.GATT_SUCCESS) { finish(false); return }
                            when (newState) {
                                BluetoothProfile.STATE_CONNECTED -> {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) g.requestMtu(247)
                                    else g.discoverServices()
                                }
                                BluetoothProfile.STATE_DISCONNECTED -> finish(false)
                            }
                        }

                        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }

                        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                            if (status != BluetoothGatt.GATT_SUCCESS) { finish(false); return }
                            val resolved = resolveCharacteristics(g.services, preferredUuids)
                            if (resolved == null) { finish(false); return }

                            writeCharacteristic = resolved.first
                            notifyCharacteristic = resolved.second

                            val notifyChar = notifyCharacteristic ?: run { finish(true); return }
                            val enabled = g.setCharacteristicNotification(notifyChar, true)
                            if (!enabled) { finish(false); return }

                            val cccd = notifyChar.getDescriptor(CCCD_UUID) ?: run { finish(true); return }
                            val value = if ((notifyChar.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0)
                                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                            else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

                            @Suppress("DEPRECATION") cccd.value = value
                            @Suppress("DEPRECATION") val ok = g.writeDescriptor(cccd)
                            if (!ok) finish(false)
                        }

                        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                            finish(status == BluetoothGatt.GATT_SUCCESS)
                        }

                        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                            appendIncoming(value)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                            @Suppress("DEPRECATION") appendIncoming(characteristic.value ?: ByteArray(0))
                        }
                    }

                    gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                        device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                    else {
                        @Suppress("DEPRECATION") device.connectGatt(context, false, callback)
                    }

                    cont.invokeOnCancellation {
                        try { gatt?.disconnect() } catch (_: Exception) {}
                        try { gatt?.close() }      catch (_: Exception) {}
                        gatt = null
                    }
                }
            }
        } catch (_: Exception) { close(); false }
    }

    suspend fun initElmSafe(): Boolean = withContext(Dispatchers.IO) {
        val log = StringBuilder()
        suspend fun s(cmd: String, timeoutMs: Long = 4_000L): String {
            val resp = withTimeoutOrNull(timeoutMs) { send(cmd) } ?: "TIMEOUT"
            log.append(cmd).append(" -> ").append(resp).append("\n")
            return resp
        }
        return@withContext try {
            s("ATZ", 12_000); delay(1_000)
            s("ATE0"); s("ATL0"); s("ATS0"); s("ATH0")
            s("ATAT2"); s("ATSTFF"); s("ATSP0"); s("ATAL")
            s("ATDP"); s("ATDPN")
            val r = s("0100", 15_000)
            lastInitLog = log.toString().trim()
            val up = r.uppercase()
            up.contains("41 00") || up.contains("4100") ||
                    up.contains("NO DATA") || up.contains("UNABLE TO CONNECT")
        } catch (e: Exception) {
            lastInitLog = (log.toString() + "\nInit exception: ${e.message}").trim()
            false
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun send(command: String): String = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val g = gatt ?: return@withLock "NO CONNECTION"
            val writeChar = writeCharacteristic ?: return@withLock "NO WRITE CHAR"

            clearIncoming()

            val payload = (command.trim() + "\r").toByteArray(Charsets.US_ASCII)
            val sent = writeCommand(g, writeChar, payload)
            if (!sent) return@withLock "ERR SEND"

            readResponse(timeoutMs = 8_000, interByteTimeoutMs = 900)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeCommand(
        g: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        payload: ByteArray
    ): Boolean {
        val canWrite = (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        if (!canWrite) return false

        characteristic.writeType = if ((characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE

        @Suppress("DEPRECATION") characteristic.value = payload
        @Suppress("DEPRECATION") val ok = g.writeCharacteristic(characteristic)
        if (ok) delay(80)
        return ok
    }

    // BUG-I CORRIGÉ : on attend TOUJOURS au moins un premier byte avant de vérifier
    // le interByteTimeout. Avant, si lastRxAt=0, idleMs était énorme → timeout immédiat.
    private fun readResponse(timeoutMs: Long, interByteTimeoutMs: Long): String {
        val deadline = System.currentTimeMillis() + timeoutMs

        synchronized(rxLock) {
            // Phase 1 : attente du premier byte (pas de timeout interByte ici)
            val firstByteDeadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < firstByteDeadline) {
                if (rxBuffer.isNotEmpty()) break
                try { rxLock.wait(60) } catch (_: Exception) { break }
            }

            // Phase 2 : lecture jusqu'au '>' ou interByte timeout
            while (System.currentTimeMillis() < deadline) {
                val current = rxBuffer.toString()
                if (current.contains('>')) break

                val idleMs = System.currentTimeMillis() - lastRxAt
                if (current.isNotEmpty() && idleMs > interByteTimeoutMs) break

                try { rxLock.wait(60) } catch (_: Exception) { break }
            }

            return rxBuffer.toString()
                .replace("\r", " ").replace("\n", " ")
                .replace(Regex("\\s+"), " ").trim()
        }
    }

    private fun appendIncoming(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        synchronized(rxLock) {
            rxBuffer.append(String(bytes, Charsets.US_ASCII))
            lastRxAt = System.currentTimeMillis()
            rxLock.notifyAll()
        }
    }

    private fun clearIncoming() {
        synchronized(rxLock) {
            rxBuffer.clear()
            // BUG-H CORRIGÉ : reset à currentTimeMillis() pour que le prochain
            // calcul d'idleMs parte d'un état cohérent
            lastRxAt = System.currentTimeMillis()
        }
    }

    private fun resolveCharacteristics(
        services: List<BluetoothGattService>,
        preferred: BleUuids
    ): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic?>? {
        fun BluetoothGattService.find(uuid: UUID?): BluetoothGattCharacteristic? =
            uuid?.let { u -> characteristics.firstOrNull { it.uuid == u } }

        if (preferred.serviceUuid != null) {
            val service = services.firstOrNull { it.uuid == preferred.serviceUuid }
            val write = service?.find(preferred.writeUuid)
            val notify = service?.find(preferred.notifyUuid)
            if (write != null) return write to (notify ?: write)
        }

        services.firstOrNull { it.uuid == NUS_SERVICE }?.let { s ->
            val write = s.find(NUS_WRITE); val notify = s.find(NUS_NOTIFY)
            if (write != null) return write to (notify ?: write)
        }

        services.firstOrNull { it.uuid == HM10_SERVICE }?.let { s ->
            val ch = s.find(HM10_CHAR); if (ch != null) return ch to ch
        }

        services.forEach { service ->
            val write = service.characteristics.firstOrNull {
                (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            }
            val notify = service.characteristics.firstOrNull {
                (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                        (it.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
            }
            if (write != null) return write to (notify ?: write)
        }
        return null
    }

    @SuppressLint("MissingPermission")
    suspend fun close() = withContext(Dispatchers.IO) {
        try { gatt?.disconnect() } catch (_: Exception) {}
        try { gatt?.close() }      catch (_: Exception) {}
        gatt = null; writeCharacteristic = null; notifyCharacteristic = null
        clearIncoming()
    }
}