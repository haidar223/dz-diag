package com.example.dz_diag

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

// ═══════════════════════════════════════════════════════════════════════════
//  ConnectionViewModel — VERSION FINALE DEFINITIF
//
//  BUG RACINE #4 — runBlocking → ANR sur thread UI
//  ─────────────────────────────────────────────────────────────────────────
//  send() = runBlocking { sendSuspend() } → bloque le Main thread → ANR.
//  Supprimé. Seul sendSuspend() est exposé.
//
//  BUG RACINE #5 — delay(50) DANS le sendMutex
//  ─────────────────────────────────────────────────────────────────────────
//  delay(50) à l'intérieur du mutex bloquait le coroutine dispatcher 50ms
//  multiplié par le nombre de commandes séquentielles. Sur 3 commandes DTC
//  (03 + 07 + 0A) = 150ms de blocage du mutex en plus des timeouts.
//  Déplacé HORS du mutex.
//
//  BUG RACINE #6 — Timeout Mode 03 trop court
//  ─────────────────────────────────────────────────────────────────────────
//  Sur ISO9141-2 (protocole 3, véhicules pre-2004), Mode 03 peut prendre
//  jusqu'à 12 secondes. L'ancien timeout de 8s coupait avant la réponse.
//  Porté à 15s pour Mode 03/07/0A.
//
//  BUG RACINE #7 — ATE0 non vérifiée → écho pollue les réponses DTC
//  ─────────────────────────────────────────────────────────────────────────
//  Si ATE0 échoue silencieusement, la réponse Mode 03 devient :
//    "03\r43 02 01 33 01 71\r>"
//  Le parser cherche 0x43 → le trouve → mais le "03" précédent polluait
//  le flux hex → le count byte était faux → DTC incorrects.
//  Fix : ATE0 répété dans initElmSafe (voir Elm327Client).
// ═══════════════════════════════════════════════════════════════════════════

class ConnectionViewModel : ViewModel() {

    var isDemoMode      by mutableStateOf(true);  private set
    var isWifiConnected by mutableStateOf(false); private set
    var isBtConnected   by mutableStateOf(false); private set
    var isConnecting    by mutableStateOf(false); private set
    var lastError       by mutableStateOf<String?>(null); private set

    private val elm       = Elm327Client()
    private val bleElm    = BleElmClient()
    private val sendMutex = Mutex()

    private suspend fun closeAll() { elm.close(); bleElm.close() }

    private fun alive() = elm.isConnected || bleElm.isConnected

    private suspend fun sendReal(cmd: String): String = when {
        bleElm.isConnected -> bleElm.send(cmd)
        elm.isConnected    -> elm.send(cmd)
        else               -> "NO CONNECTION"
    }

    // ── Connexion Wi-Fi ───────────────────────────────────────────────────
    fun connectWifi(host: String, port: Int = 35000) {
        val h = host.trim(); val p = if (port <= 0) 35000 else port
        if (h.isBlank()) { resetToDemo("IP vide."); return }
        viewModelScope.launch {
            isConnecting = true; lastError = null
            try {
                withContext(Dispatchers.IO) { closeAll() }
                val ports = listOf(p, 35000, 23, 2000, 80, 8080).distinct()
                var ok = false; var usedPort: Int? = null
                for (c in ports) {
                    ok = withTimeout(7_000) { elm.connectWifi(h, c) }
                    if (ok) { usedPort = c; break }
                }
                if (!ok) { resetToDemo("Wi-Fi échoué — IP: $h — Ports: ${ports.joinToString()}"); return@launch }

                val initOk = withTimeout(120_000) { elm.initElmSafe() }
                if (!initOk) {
                    withContext(Dispatchers.IO) { closeAll() }
                    resetToDemo("ELM connecté (port $usedPort) mais init OBD échouée.\n• Contact ON ?\n${elm.lastInitLog.take(400)}")
                    return@launch
                }
                isWifiConnected = true; isBtConnected = false; isDemoMode = false
            } catch (e: Exception) {
                withContext(Dispatchers.IO) { closeAll() }
                resetToDemo("Erreur Wi-Fi: ${e.message ?: "inconnue"}")
            } finally { isConnecting = false }
        }
    }

    // ── Connexion Bluetooth ───────────────────────────────────────────────
    fun connectBt(device: BluetoothDevice) {
        viewModelScope.launch {
            isConnecting = true; lastError = null
            try {
                withContext(Dispatchers.IO) { closeAll() }
                val ok = withTimeout(8_000) { elm.connectBt(device) }
                if (!ok) { resetToDemo("Connexion BT échouée."); return@launch }

                val initOk = withTimeout(120_000) { elm.initElmSafe() }
                if (!initOk) {
                    withContext(Dispatchers.IO) { closeAll() }
                    resetToDemo("BT connecté mais init OBD échouée.\n• Contact ON ?\n${elm.lastInitLog.take(400)}")
                    return@launch
                }
                isBtConnected = true; isWifiConnected = false; isDemoMode = false
            } catch (e: Exception) {
                withContext(Dispatchers.IO) { closeAll() }
                resetToDemo("Erreur BT: ${e.message ?: "inconnue"}")
            } finally { isConnecting = false }
        }
    }

    // ── Connexion BLE ─────────────────────────────────────────────────────
    fun connectBle(context: Context, device: BluetoothDevice, uuids: BleUuids = BleUuids()) {
        viewModelScope.launch {
            isConnecting = true; lastError = null
            try {
                withContext(Dispatchers.IO) { closeAll() }
                val ok = withTimeout(20_000) { bleElm.connect(context.applicationContext, device, uuids) }
                if (!ok) { resetToDemo("Connexion BLE échouée."); return@launch }
                val initOk = withTimeout(60_000) { bleElm.initElmSafe() }
                if (!initOk) {
                    withContext(Dispatchers.IO) { bleElm.close() }
                    resetToDemo("BLE init échouée.\n${bleElm.lastInitLog.take(400)}")
                    return@launch
                }
                isBtConnected = true; isWifiConnected = false; isDemoMode = false
            } catch (e: Exception) {
                withContext(Dispatchers.IO) { bleElm.close() }
                resetToDemo("Erreur BLE: ${e.message ?: "inconnue"}")
            } finally { isConnecting = false }
        }
    }

    fun connectWifiDemo() { lastError = null; isDemoMode = true; isWifiConnected = false; isBtConnected = false }
    fun connectBtDemo()   { lastError = null; isDemoMode = true; isBtConnected = false;  isWifiConnected = false }
    fun connectWifi()     = connectWifiDemo()
    fun connectBt()       = connectBtDemo()

    // ── ENVOI OBD — VERSION DÉFINITIVE ────────────────────────────────────
    suspend fun sendSuspend(command: String): String {
        val cmd = command.trim()
        if (cmd.isBlank()) return "ERR: empty"
        if (isDemoMode || (!isWifiConnected && !isBtConnected) || !alive()) return demoSend(cmd)

        val up = cmd.uppercase()

        // BUG-5 : delay HORS du mutex
        delay(80)

        // Timeouts généreux — essentiels pour ISO9141 lent
        val timeoutMs: Long = when {
            up == "03"             -> 15_000L
            up == "07"             -> 15_000L
            up == "0A"             -> 15_000L
            up == "04"             ->  8_000L
            up == "0101"           -> 12_000L
            up.startsWith("09")    -> 15_000L
            up.startsWith("06")    -> 12_000L
            up.startsWith("05")    -> 12_000L
            up.startsWith("02")    -> 10_000L
            up.startsWith("01")    ->  8_000L
            up.startsWith("AT")    ->  4_000L
            else                   ->  8_000L
        }

        // ATH1 uniquement pour Mode 09 (VIN multi-frame CAN)
        val needH1 = up.startsWith("09")

        return try {
            sendMutex.withLock {
                if (needH1) {
                    withTimeoutOrNull(2_500) { sendReal("ATH1") }
                    withTimeoutOrNull(600)   { sendReal("ATCAF1") }
                }
                val result = withTimeoutOrNull(timeoutMs) { sendReal(cmd) } ?: "TIMEOUT"
                if (needH1) {
                    withTimeoutOrNull(2_000) { sendReal("ATH0") }
                    withTimeoutOrNull(600)   { sendReal("ATCAF0") }
                }
                result
            }
        } catch (e: Exception) {
            val msg = e.message ?: "erreur"
            lastError = msg
            if (!alive()) resetToDemo("Connexion perdue: $msg")
            "ERR: $msg"
        }
    }

    // Supprimé — BUG-4
    fun send(command: String): String {
        throw UnsupportedOperationException("Utilise sendSuspend() dans une coroutine")
    }
    fun sendBlocking(command: String): String = send(command)

    fun disconnect(msg: String? = null) {
        viewModelScope.launch {
            isConnecting = true
            try { withContext(Dispatchers.IO) { closeAll() } }
            finally { isConnecting = false; resetToDemo(msg ?: "Déconnecté.") }
        }
    }

    fun wifiDisconnected() { isWifiConnected = false; if (!isBtConnected) isDemoMode = true }
    fun btDisconnected()   { isBtConnected   = false; if (!isWifiConnected) isDemoMode = true }

    fun resetToDemo(msg: String? = null) {
        isWifiConnected = false; isBtConnected = false; isDemoMode = true; lastError = msg
    }

    // ── DEMO ─────────────────────────────────────────────────────────────
    private fun demoSend(cmd: String): String = when (cmd.trim().uppercase()) {
        "ATZ"                              -> "ELM327 v1.5 >"
        "ATE0","ATL0","ATS0","ATS1","ATH0","ATH1",
        "ATAL","ATAT1","ATAT2","ATFE",
        "ATST96","ATST64","ATSTFF",
        "ATSP0","ATSP6","ATCAF0","ATCAF1" -> "OK >"
        "ATDP"  -> "AUTO, ISO 15765-4 (CAN 11/500) >"
        "ATDPN" -> "6 >"
        // Mode 01
        "0100"  -> "41 00 BE 3F A8 13 >"
        "0101"  -> "41 01 00 07 E5 00 >"
        "0104"  -> "41 04 3C >"
        "0105"  -> "41 05 7B >"
        "010B"  -> "41 0B 49 >"
        "010C"  -> "41 0C 1A F8 >"
        "010D"  -> "41 0D 3C >"
        "010E"  -> "41 0E 80 >"
        "010F"  -> "41 0F 44 >"
        "0110"  -> "41 10 04 D2 >"
        "0111"  -> "41 11 3D >"
        "012F"  -> "41 2F 96 >"
        "0142"  -> "41 42 39 28 >"
        "0120"  -> "41 20 80 00 00 00 >"
        "0140"  -> "41 40 40 A0 00 00 >"
        "0160"  -> "41 60 00 00 00 00 >"
        // Mode 02
        "0200"  -> "42 00 BE 3F A8 13 >"
        "0202"  -> "42 02 01 33 >"
        "0205"  -> "42 05 81 >"
        "0206"  -> "42 06 78 >"
        "0207"  -> "42 07 8F >"
        "020B"  -> "42 0B 49 >"
        "020C"  -> "42 0C 1C E8 >"
        "020D"  -> "42 0D 3E >"
        "020E"  -> "42 0E 80 >"
        "020F"  -> "42 0F 44 >"
        "0210"  -> "42 10 04 D2 >"
        "0211"  -> "42 11 3D >"
        "0214"  -> "42 14 87 A0 >"
        // Mode 03/04/07/0A
        "03"    -> "43 02 01 33 01 71 >"
        "04"    -> "44 >"
        "07"    -> "47 01 01 74 00 00 >"
        "0A"    -> "4A 00 >"
        // Mode 06
        "0600"  -> "46 00 FF FF FF 00 >"
        "0601"  -> "46 01 81 13 88 06 40 1F 40 >"
        "0602"  -> "46 02 82 12 00 06 40 1F 40 >"
        "0603"  -> "46 03 83 09 C4 00 00 0B B8 >"
        "0604"  -> "46 04 84 07 D0 05 DC 09 C4 >"
        "0605"  -> "46 05 85 01 68 00 FA 03 20 >"
        "0606"  -> "46 06 86 01 9A 00 FA 03 84 >"
        "0607"  -> "46 07 87 7F FF 60 00 9F FF >"
        "0608"  -> "46 08 88 12 8B 06 40 1F 40 >"
        "0620"  -> "46 20 A0 FF FF FF 00 >"
        // Mode 09
        "0900"  -> "49 00 54 40 00 00 >"
        "0902"  -> "014 \n0: 49 02 01 57 42 41 \n1: 33 41 35 47 35 39 44 \n2: 4E 50 32 36 30 38 32 >"
        "0904"  -> "49 04 45 43 4D 30 30 31 20 20 20 >"
        "0906"  -> "49 06 A1 B2 C3 D4 E5 F6 >"
        "0908"  -> "49 08 06 >"
        "090A"  -> "49 0A 42 4F 53 43 48 20 4D 45 37 2E 39 2E 37 >"
        else    -> "NO DATA >"
    }
}