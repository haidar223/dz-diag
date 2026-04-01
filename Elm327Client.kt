package com.example.dz_diag

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

// ═══════════════════════════════════════════════════════════════════════════
//  Elm327Client — VERSION FINALE DEFINITIF
//
//  BUG RACINE #1 — Bluetooth : available() retourne TOUJOURS 0
//  ─────────────────────────────────────────────────────────────────────────
//  L'ancien code faisait :
//      val avail = input.available()   ← sur BluetoothSocket = TOUJOURS 0
//      if (avail > 0) { read... }      ← jamais vrai → réponse vide
//  Résultat : toutes les commandes BT retournaient "" → parseur ne trouvait
//  rien → DTC vide, Moniteurs vide, tout vide.
//
//  FIX : deux chemins séparés :
//    • BT   → Thread bloquant + read(buf) jusqu'à '>'
//    • WiFi → boucle available() (fonctionne bien sur TCP)
//
//  BUG RACINE #2 — Init : ATE0 non confirmé → echo reste ON
//  ─────────────────────────────────────────────────────────────────────────
//  Si l'ELM327 n'avait pas appliqué ATE0, les réponses contenaient l'écho :
//      "03\r43 02 01 33 01 71\r>"
//  Le byte "03" (=0x03) précédait "43" → parseur lisait 0x03 comme
//  premier byte DTC → code invalide.
//  FIX : double vérification ATE0, et ATS1 au lieu de ATS0 (avec espaces
//  = plus fiable sur les clones) + ATFE pour vider le buffer.
//
//  BUG RACINE #3 — ATSTFF sur ISO9141 bloque 25 secondes
//  ─────────────────────────────────────────────────────────────────────────
//  Combiné avec ATAT2, ATSTFF causait un timeout infini sur véhicules
//  ISO9141 lents. Remplacé par ATST96 (150ms, valeur stable universelle).
// ═══════════════════════════════════════════════════════════════════════════

class Elm327Client {

    // BT : streams RAW (pas BufferedInputStream — available() = 0 sur BT !)
    private var btSocket: BluetoothSocket? = null
    private var btRawIn:  InputStream?     = null
    private var btRawOut: OutputStream?    = null

    // WiFi : streams bufferisés (available() fonctionne sur TCP)
    private var wifiSocket: Socket?             = null
    private var wifiIn:     BufferedInputStream?  = null
    private var wifiOut:    BufferedOutputStream? = null

    private val ioLock = Any()

    @Volatile var lastInitLog: String = ""; private set

    val isConnected: Boolean get() {
        val btOk   = btSocket?.isConnected == true && btRawIn != null && btRawOut != null
        val wifiOk = try { wifiSocket?.let { s -> s.isConnected && !s.isInputShutdown } == true && wifiIn != null }
        catch (_: Exception) { false }
        return btOk || wifiOk
    }

    @Suppress("MissingPermission")
    suspend fun connectBt(device: BluetoothDevice): Boolean = withContext(Dispatchers.IO) {
        try {
            close()
            BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
            val sock = device.createRfcommSocketToServiceRecord(
                UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))
            btSocket = sock
            sock.connect()
            // Streams RAW — PAS de BufferedInputStream (available()=0 sur BT)
            btRawIn  = sock.inputStream
            btRawOut = sock.outputStream
            true
        } catch (_: Exception) { close(); false }
    }

    suspend fun connectWifi(host: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            close()
            val s = Socket()
            s.reuseAddress = true; s.tcpNoDelay = true
            s.keepAlive = true;    s.soTimeout  = 18_000
            s.connect(InetSocketAddress(host, port), 10_000)
            wifiSocket = s
            wifiIn  = BufferedInputStream(s.getInputStream(),  8192)
            wifiOut = BufferedOutputStream(s.getOutputStream(), 4096)
            true
        } catch (_: Exception) { close(); false }
    }

    suspend fun initElmSafe(): Boolean = withContext(Dispatchers.IO) {
        val log = StringBuilder()
        fun s(cmd: String, ms: Long = 3_000L, iby: Long = 1_200L): String {
            val r = sendRaw(cmd, ms, iby); log.append("$cmd -> $r\n"); return r
        }
        return@withContext try {
            // Reset
            s("ATZ", 8_000, 4_000); Thread.sleep(1_500)

            // Echo off — CRITIQUE : on boucle jusqu'à confirmation
            repeat(3) { s("ATE0", 2_000) }

            s("ATL0", 2_000)   // Linefeeds off
            // ATS1 = espaces ON  → tokens de longueur 2 garantis → parsing fiable
            s("ATS1", 2_000)
            s("ATH0", 2_000)   // Headers off
            s("ATFE", 2_000)   // Forget Events = vide buffer interne ELM
            s("ATAT1", 2_000)  // Adaptive timing mode 1 (stable ISO + CAN)
            s("ATST96", 2_000) // Timeout 150ms (stable, pas ATSTFF qui bloque)
            s("ATSP0", 2_000)  // Protocol auto
            s("ATAL",  2_000)  // Allow Long frames
            val dpn = s("ATDPN", 2_000)

            // Si CAN détecté → passer en ATAT2 pour plus de réactivité
            val code = dpn.replace(Regex("[^0-9A-Fa-f]"),"").uppercase().take(1)
            if (code in listOf("6","7","8","9","A")) s("ATAT2", 2_000)

            fun ok(r: String): Boolean {
                val u = r.uppercase()
                return u.contains("41") || u.contains("NO DATA") ||
                        u.contains("UNABLE TO CONNECT") || u.contains("OK")
            }

            // Test de communication avec l'ECU
            var linked = ok(s("0100", 28_000, 6_000))
            if (!linked) {
                for (p in listOf("6","7","8","9","5","4","3","2","1","A")) {
                    s("ATSP$p", 2_000); s("ATAL", 2_000)
                    if (ok(s("0100", 15_000, 6_000))) { linked = true; break }
                }
            }
            lastInitLog = log.toString().trim()
            linked
        } catch (e: Exception) {
            lastInitLog = log.toString() + "\nException: ${e.message}"
            false
        }
    }

    suspend fun send(command: String): String = withContext(Dispatchers.IO) {
        sendRaw(command)
    }

    private fun sendRaw(cmd: String, timeoutMs: Long = 5_000L, interByteMs: Long = 1_000L): String =
        synchronized(ioLock) {
            if (btRawIn != null && btRawOut != null)
                sendRawBt(cmd, timeoutMs)
            else
                sendRawWifi(cmd, timeoutMs, interByteMs)
        }

    // ── BT : lecture BLOQUANTE par chunks (available() inutilisable sur BT) ──
    private fun sendRawBt(cmd: String, timeoutMs: Long): String {
        val out = btRawOut ?: return "NO CONNECTION"
        val inp = btRawIn  ?: return "NO CONNECTION"
        return try {
            out.write((cmd.trim() + "\r").toByteArray(Charsets.US_ASCII))
            out.flush()

            val sb = StringBuilder()
            val result = arrayOfNulls<String>(1)

            val t = Thread {
                try {
                    Thread.sleep(25) // Laisse l'ELM traiter la commande
                    val buf = ByteArray(512) // Chunk = 512 bytes, bien plus rapide qu'1 byte
                    while (!Thread.currentThread().isInterrupted) {
                        val n = inp.read(buf) // BLOQUANT — correct sur BT
                        if (n <= 0) break
                        sb.append(String(buf, 0, n, Charsets.US_ASCII))
                        if (sb.contains('>')) break
                    }
                } catch (_: Exception) {}
                result[0] = sb.toString()
            }
            t.isDaemon = true; t.start(); t.join(timeoutMs)

            if (t.isAlive) {
                try { inp.close() } catch (_: Exception) {}
                try { btRawIn = btSocket?.inputStream } catch (_: Exception) { btRawIn = null }
                t.interrupt()
            }

            (result[0] ?: sb.toString())
                .replace("\r"," ").replace("\n"," ")
                .replace(Regex("\\s+")," ").trim()
        } catch (e: Exception) { "ERR BT: ${e.message}" }
    }

    // ── WiFi : boucle available() (TCP fonctionne correctement) ──────────────
    private fun sendRawWifi(cmd: String, timeoutMs: Long, interByteMs: Long): String {
        val out   = wifiOut ?: return "NO CONNECTION"
        val input = wifiIn  ?: return "NO CONNECTION"

        // Vider le buffer avant envoi
        try { val b = ByteArray(4096); while (input.available() > 0) input.read(b) } catch (_: Exception) {}
        Thread.sleep(25)

        return try {
            out.write((cmd.trim() + "\r").toByteArray(Charsets.US_ASCII)); out.flush()

            val sb = StringBuilder(); val buf = ByteArray(4096)
            val deadline = System.currentTimeMillis() + timeoutMs
            var lastData = System.currentTimeMillis()

            while (System.currentTimeMillis() < deadline) {
                val avail = try { input.available() } catch (_: Exception) { break; 0 }
                if (avail > 0) {
                    val n = try { input.read(buf, 0, minOf(buf.size, avail)) } catch (_: Exception) { break }
                    if (n > 0) {
                        sb.append(String(buf, 0, n, Charsets.US_ASCII))
                        lastData = System.currentTimeMillis()
                        if (sb.contains('>')) break
                    }
                } else {
                    if (sb.isNotEmpty()) {
                        val u = sb.toString().uppercase()
                        val busy = u.contains("SEARCHING") || u.contains("BUS INIT") ||
                                u.contains("CONNECTING") || u.contains("BUS BUSY")
                        if (!busy && System.currentTimeMillis() - lastData > interByteMs) break
                    }
                    Thread.sleep(15)
                }
            }
            sb.toString().replace("\r"," ").replace("\n"," ").replace(Regex("\\s+")," ").trim()
        } catch (e: Exception) { "ERR WIFI: ${e.message}" }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        try { btRawIn?.close()  } catch (_: Exception) {}
        try { btRawOut?.close() } catch (_: Exception) {}
        try { btSocket?.close() } catch (_: Exception) {}
        try { wifiIn?.close()   } catch (_: Exception) {}
        try { wifiOut?.close()  } catch (_: Exception) {}
        try { wifiSocket?.close()} catch (_: Exception) {}
        btRawIn = null; btRawOut = null; btSocket = null
        wifiIn  = null; wifiOut  = null; wifiSocket = null
    }
}