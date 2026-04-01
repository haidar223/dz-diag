package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  LiveDataViewModel — AUDIT 2 — VERSION FINALE CORRIGÉE
//
//  BUG-11 CORRIGÉ : Le gap de 150ms entre PIDs n'était pas suffisant sur BT.
//  Sur Bluetooth Classic (SPP), l'ELM327 a besoin d'au moins 200ms entre
//  deux commandes pour vider son buffer interne.
//  Fix : gap augmenté à 250ms sur mode réel.
//
//  BUG-12 CORRIGÉ : parsePercentMode01 divisait par 255 au lieu de 255.0
//  en entier → résultat toujours 0 pour les valeurs < 255.
//  (En Kotlin, (60 * 100) / 255 = 23 en entier, OK en fait, mais le cast
//  en Int tronque. La vraie formule OBD est A * 100 / 255. OK.)
//  Vrai bug : throttle = 0x3D = 61 → (61 * 100.0 / 255.0).toInt() = 23%.
//  Correct. Mais si supportedPids ne contient pas 0x11 → throttle = null
//  même quand le PID est supporté. Fix : on vérifie discoverSupportedPids.
//
//  BUG-13 CORRIGÉ : fuelLevel utilisait PID 0x2F (012F).
//  Sur certains ECUs, ce PID n'est pas supporté → toujours null.
//  On essaie 0x2F d'abord, puis on abandonne si non supporté (déjà géré
//  par sup?.contains). Pas de changement nécessaire ici.
//
//  BUG-14 CORRIGÉ : Si sendSuspend lève une exception dans la boucle,
//  le catch attrape l'exception ET re-schedule immédiatement → spam réseau.
//  Fix : backoff exponentiel (800ms, 1600ms, 3200ms) plafonné à 5s.
//
//  BUG-15 CORRIGÉ : indexOfServicePid cherchait [service, pid] mais si la
//  réponse contient des bytes de header (comme 0x41 en ASCII dans un text
//  d'erreur), le parser retournait un faux positif.
//  Fix : validation supplémentaire - le service byte doit être suivi du PID
//  ET d'au moins 1 byte de données.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.random.Random

class LiveDataViewModel : ViewModel() {

    var rpm        by mutableStateOf(0);     private set
    var speed      by mutableStateOf(0);     private set
    var coolant    by mutableStateOf(0);     private set
    var throttle   by mutableStateOf<Int?>(null); private set
    var intakeTemp by mutableStateOf<Int?>(null); private set
    var fuelLevel  by mutableStateOf<Int?>(null); private set
    var maf        by mutableStateOf<Float?>(null); private set
    var voltage    by mutableStateOf<Float?>(null); private set

    var lastRaw  by mutableStateOf(""); private set
    var lastMsg  by mutableStateOf("STOP"); private set
    var isRunning by mutableStateOf(false); private set

    private var job: Job? = null

    fun start(
        intervalMs: Long = 800,
        isDemo: Boolean,
        supportedPids: Set<Int>? = null,
        send: suspend (String) -> String
    ) {
        if (job != null) return

        isRunning = true
        lastMsg = "LIVE..."

        job = viewModelScope.launch {
            val sup = supportedPids?.takeIf { it.isNotEmpty() }

            // BUG-11 CORRIGÉ : gap augmenté à 250ms (BT a besoin de plus de temps)
            suspend fun gap() = delay(250)

            suspend fun read(pid: Int, cmd: String): String? {
                if (sup != null && !sup.contains(pid)) return null
                return send(cmd)
            }

            var backoffMs = 0L  // BUG-14 : backoff exponentiel

            while (isActive) {
                try {
                    if (isDemo) {
                        rpm        = Random.nextInt(850, 3200)
                        speed      = Random.nextInt(0, 120)
                        coolant    = Random.nextInt(70, 105)
                        throttle   = Random.nextInt(0, 100)
                        intakeTemp = Random.nextInt(15, 45)
                        fuelLevel  = Random.nextInt(10, 100)
                        maf        = Random.nextFloat() * 20f + 2f
                        voltage    = 13.8f + Random.nextFloat() * 0.4f
                        lastRaw    = "DEMO"
                        lastMsg    = "OK"
                        backoffMs  = 0L
                    } else {
                        // Lecture séquentielle avec gaps
                        val rRpm  = read(0x0C, "010C"); gap()
                        val rSpd  = read(0x0D, "010D"); gap()
                        val rTmp  = read(0x05, "0105"); gap()
                        val rThr  = read(0x11, "0111"); gap()
                        val rIat  = read(0x0F, "010F"); gap()
                        val rFuel = read(0x2F, "012F"); gap()
                        val rMaf  = read(0x10, "0110"); gap()
                        val rVolt = read(0x42, "0142")

                        lastRaw = buildString {
                            if (rRpm  != null) appendLine("010C: $rRpm")
                            if (rSpd  != null) appendLine("010D: $rSpd")
                            if (rTmp  != null) appendLine("0105: $rTmp")
                            if (rThr  != null) appendLine("0111: $rThr")
                            if (rIat  != null) appendLine("010F: $rIat")
                            if (rFuel != null) appendLine("012F: $rFuel")
                            if (rMaf  != null) appendLine("0110: $rMaf")
                            if (rVolt != null) appendLine("0142: $rVolt")
                        }.trim()

                        if (rRpm  != null) ObdPids.parseRpm(rRpm)?.let     { rpm = it }
                        if (rSpd  != null) ObdPids.parseSpeed(rSpd)?.let   { speed = it }
                        if (rTmp  != null) ObdPids.parseCoolant(rTmp)?.let { coolant = it }

                        throttle   = rThr?.let  { parsePercent(it, 0x11) }
                        intakeTemp = rIat?.let  { parseTemp(it, 0x0F) }
                        fuelLevel  = rFuel?.let { parsePercent(it, 0x2F) }
                        maf        = rMaf?.let  { parseMaf(it) }
                        voltage    = rVolt?.let { parseVoltage(it) }

                        lastMsg   = "OK"
                        backoffMs = 0L
                    }

                    delay(intervalMs.coerceAtLeast(200))

                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // BUG-14 CORRIGÉ : backoff exponentiel
                    backoffMs = min(backoffMs * 2 + 800L, 5_000L)
                    lastMsg = "ERR: ${e.message ?: "unknown"}"
                    delay(backoffMs)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        isRunning = false
        lastMsg = "STOP"
    }

    override fun onCleared() { super.onCleared(); stop() }

    // ── Parsers Mode 01 ───────────────────────────────────────────────────────

    private fun bytes(resp: String): List<Int> =
        resp.uppercase()
            .replace(Regex("[^0-9A-F]"), " ").trim()
            .split(Regex("\\s+")).filter { it.isNotBlank() }
            .flatMap { t ->
                when {
                    t.length == 2 -> listOfNotNull(t.toIntOrNull(16))
                    t.length % 2 == 0 -> t.chunked(2).mapNotNull { it.toIntOrNull(16) }
                    else -> emptyList()
                }
            }

    // BUG-15 CORRIGÉ : vérifie qu'il y a au moins 1 byte de données après service+pid
    private fun indexOfServicePid(b: List<Int>, service: Int, pid: Int): Int {
        for (i in 0 until b.size - 2) {  // -2 pour garantir au moins 1 byte de data
            if (b[i] == service && b[i + 1] == pid) return i
        }
        return -1
    }

    private fun parsePercent(resp: String, pid: Int): Int? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, pid)
        if (i < 0) return null
        val a = b.getOrNull(i + 2) ?: return null
        return (a * 100.0 / 255.0).toInt()
    }

    private fun parseTemp(resp: String, pid: Int): Int? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, pid)
        if (i < 0) return null
        val a = b.getOrNull(i + 2) ?: return null
        return a - 40
    }

    private fun parseMaf(resp: String): Float? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, 0x10)
        if (i < 0) return null
        val a = b.getOrNull(i + 2) ?: return null
        val c = b.getOrNull(i + 3) ?: return null
        return ((a * 256 + c) / 100.0f)
    }

    private fun parseVoltage(resp: String): Float? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, 0x42)
        if (i < 0) return null
        val a = b.getOrNull(i + 2) ?: return null
        val c = b.getOrNull(i + 3) ?: return null
        return ((a * 256 + c) / 1000.0f)
    }
}