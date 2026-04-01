package com.example.dz_diag

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket

class ElmWifiTransport(
    private val host: String = "192.168.0.10",
    private val port: Int = 35000
) : ObdTransport {

    private var socket: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: PrintWriter? = null

    override val isConnected: Boolean
        get() = socket?.isConnected == true

    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            socket = Socket(host, port)
            reader = BufferedReader(InputStreamReader(socket!!.getInputStream()))
            writer = PrintWriter(socket!!.getOutputStream(), true)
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
        writer?.print(command)
        writer?.flush()

        val sb = StringBuilder()
        var line: String?

        while (true) {
            line = reader?.readLine()
            if (line == null) break
            sb.append(line).append("\n")
            if (line.contains(">")) break
        }

        sb.toString()
    }
}
