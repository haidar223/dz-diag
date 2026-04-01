package com.example.dz_diag

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID

class ElmBtClient {
    private var socket: BluetoothSocket? = null
    private var reader: BufferedReader? = null
    private var writer: OutputStreamWriter? = null

    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun listBondedDevices() =
        BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList() ?: emptyList()

    @SuppressLint("MissingPermission")
    fun connectByAddress(address: String) {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: error("No Bluetooth adapter")
        val device = adapter.getRemoteDevice(address)
        adapter.cancelDiscovery()

        socket = device.createRfcommSocketToServiceRecord(sppUuid)
        socket!!.connect()

        reader = BufferedReader(InputStreamReader(socket!!.inputStream))
        writer = OutputStreamWriter(socket!!.outputStream)
    }

    fun send(cmd: String): String {
        val w = writer ?: throw IllegalStateException("Not connected")
        val r = reader ?: throw IllegalStateException("Not connected")

        w.write(cmd.trim() + "\r")
        w.flush()

        val sb = StringBuilder()
        while (true) {
            val ch = r.read()
            if (ch == -1) break
            val c = ch.toChar()
            sb.append(c)
            if (c == '>') break
        }
        return sb.toString()
    }

    fun close() {
        try { writer?.close() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        writer = null; reader = null; socket = null
    }
}
