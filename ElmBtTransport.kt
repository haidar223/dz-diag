package com.example.dz_diag

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class ElmBtTransport(
    private val device: BluetoothDevice
) : ObdTransport {

    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override val isConnected: Boolean
        get() = socket?.isConnected == true

    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            val uuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
            socket = device.createRfcommSocketToServiceRecord(uuid)
            socket?.connect()
            input = socket?.inputStream
            output = socket?.outputStream
            true
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun disconnect() {
        try {
            socket?.close()
        } catch (_: Exception) {}
    }

    override suspend fun send(command: String): String = withContext(Dispatchers.IO) {
        output?.write(command.toByteArray())
        output?.flush()

        val buffer = ByteArray(1024)
        val sb = StringBuilder()
        var read: Int

        do {
            read = input?.read(buffer) ?: -1
            if (read > 0) {
                sb.append(String(buffer, 0, read))
            }
        } while (!sb.contains(">") && read > 0)

        sb.toString()
    }
}
