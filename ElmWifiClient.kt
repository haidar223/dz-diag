package com.example.dz_diag


import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Socket

class ElmWifiClient {

    private var socket: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: OutputStreamWriter? = null

    fun isConnected(): Boolean =
        socket?.isConnected == true && socket?.isClosed == false

    fun connect(ip: String, port: Int) {
        socket = Socket(ip, port)
        reader = BufferedReader(InputStreamReader(socket!!.getInputStream()))
        writer = OutputStreamWriter(socket!!.getOutputStream())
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
        writer = null
        reader = null
        socket = null
    }
}
