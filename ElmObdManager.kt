package com.example.dz_diag

import kotlinx.coroutines.delay

class ElmObdManager(private val transport: ObdTransport) {

    suspend fun connectAndInit(): Boolean {
        val ok = transport.connect()
        if (!ok) return false

        // Init ELM (classique et stable)
        send("ATZ")          // reset
        delay(500)
        send("ATE0")         // echo off
        send("ATL0")         // linefeeds off
        send("ATS0")         // spaces off
        send("ATH0")         // headers off
        send("ATSP0")        // auto protocol

        // petit test : mode 01 pid 00 (supported pids)
        val r = send("0100")
        return r.contains("41") // réponse OBD typique
    }

    suspend fun disconnect() {
        transport.disconnect()
    }

    suspend fun readRpm(): Int? {
        val raw = send("010C")
        // 41 0C AA BB  -> rpm = (A*256 + B)/4
        val bytes = ObdParser.extractModePidBytes(raw, mode = 0x41, pid = 0x0C) ?: return null
        if (bytes.size < 2) return null
        val a = bytes[0]
        val b = bytes[1]
        return ((a * 256) + b) / 4
    }

    suspend fun readSpeedKmh(): Int? {
        val raw = send("010D")
        // 41 0D AA -> speed = A
        val bytes = ObdParser.extractModePidBytes(raw, mode = 0x41, pid = 0x0D) ?: return null
        return bytes.firstOrNull()
    }

    suspend fun readCoolantC(): Int? {
        val raw = send("0105")
        // 41 05 AA -> temp = A - 40
        val bytes = ObdParser.extractModePidBytes(raw, mode = 0x41, pid = 0x05) ?: return null
        return bytes.firstOrNull()?.minus(40)
    }

    suspend fun readVin(): String? {
        val raw = send("0902")
        return ObdParser.parseVin(raw)
    }

    suspend fun readDtcs(): List<String> {
        val raw = send("03")
        return ObdParser.parseDtcs(raw)
    }

    suspend fun clearDtcs(): Boolean {
        val raw = send("04")
        // souvent: "44" ou "OK"
        return raw.contains("44") || raw.contains("OK", ignoreCase = true)
    }

    private suspend fun send(cmd: String): String {
        // ELM veut souvent \r à la fin
        return transport.send(cmd.trim() + "\r")
    }
}
