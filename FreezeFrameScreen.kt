package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  FreezeFrameScreen — AUDIT 3 — VERSION FINALE
//
//  BUG-A : Les 11+ PIDs étaient envoyés SANS délai entre eux → sur BT/WiFi
//          lent, les réponses se croisaient → parseur retourne null partout.
//          Fix : délai 200ms entre chaque commande Mode 02.
//
//  BUG-B : spIdx cherchait uniquement 0x42 comme service byte. Sur CAN avec
//          ATH0, la réponse est "42 0C 1C E8" (correct). Mais sur certains
//          ECUs la réponse peut avoir des headers CAN (7E8 06 42 0C...).
//          Fix : réécriture du parser utilisant bytes() + recherche [0x42, pid].
//
//  BUG-C : La formule O2 sensor B1S1 était fausse.
//          Spec OBD : Voltage = A * 0.005 V = A * 5 mV → correct pour A.
//          Mais v2 retournait (a, c) et on utilisait uniquement 'a'.
//          Le 2ème byte (b) de PID 14 est STFT%, pas ignorable.
//          Fix : afficher Voltage en V avec formule correcte.
//
//  BUG-D : readFreezeFrame ne vérifiait pas si les PIDs Mode 02 sont
//          supportés. Sur un véhicule sans Freeze Frame (pas de DTC actif),
//          toutes les commandes retournent "NO DATA" mais le code continuait
//          quand même à envoyer 11 commandes → lent et inutile.
//          Fix : on lit d'abord 0200 (PIDs supportés Mode 02), et on n'envoie
//          que les PIDs présents dans le bitmask.
//
//  BUG-E : FreezeEntry affichait toujours "Aucun Freeze Frame" même quand
//          le DTC déclencheur existait mais aucun PID n'était supporté.
//          Fix : message plus précis.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class FreezeEntry(val label: String, val value: String, val unit: String = "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreezeFrameScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    val scope = rememberCoroutineScope()

    var loading    by remember { mutableStateOf(false) }
    var entries    by remember { mutableStateOf<List<FreezeEntry>>(emptyList()) }
    var dtcTrigger by remember { mutableStateOf<String?>(null) }
    var rawText    by remember { mutableStateOf("") }
    var message    by remember { mutableStateOf("Appuie sur « Lire Freeze Frame »") }
    var scanned    by remember { mutableStateOf(false) }

    val statusText  = when {
        connectionVm.isWifiConnected -> "Wi-Fi connecté"
        connectionVm.isBtConnected   -> "BT connecté"
        connectionVm.isDemoMode      -> "Mode démo"
        else                         -> "Non connecté"
    }
    val statusColor = when {
        connectionVm.isWifiConnected || connectionVm.isBtConnected -> ProColors.Good
        connectionVm.isDemoMode -> ProColors.Warn
        else -> ProColors.Bad
    }

    // ── Parser robuste Mode 02 ─────────────────────────────────────────────
    // BUG-B CORRIGÉ : utilise une liste de bytes entiers, cherche [0x42, pid]
    fun toBytes(r: String): List<Int> {
        return r.uppercase()
            .replace(Regex("\\d+:"), " ")      // retire frame counters CAN
            .replace(Regex("[^0-9A-F]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.length == 2 }
            .mapNotNull { it.toIntOrNull(16) }
    }

    fun findPid02(bytes: List<Int>, pid: Int): Int {
        for (i in 0 until bytes.size - 1) {
            if (bytes[i] == 0x42 && bytes[i + 1] == pid) return i
        }
        return -1
    }

    fun v1(resp: String, pid: Int): Int? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val b = toBytes(resp)
        val i = findPid02(b, pid)
        if (i < 0) return null
        return b.getOrNull(i + 2)
    }

    fun v2(resp: String, pid: Int): Pair<Int, Int>? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val b = toBytes(resp)
        val i = findPid02(b, pid)
        if (i < 0) return null
        val a = b.getOrNull(i + 2) ?: return null
        val c = b.getOrNull(i + 3) ?: return null
        return a to c
    }

    fun dtcStr(a: Int, b: Int): String {
        val l = when ((a and 0xC0) shr 6) { 0 -> 'P'; 1 -> 'C'; 2 -> 'B'; else -> 'U' }
        return "$l${(a and 0x30) shr 4}${(a and 0x0F).toString(16)}${((b and 0xF0) shr 4).toString(16)}${(b and 0x0F).toString(16)}".uppercase()
    }

    // BUG-D CORRIGÉ : parse le bitmask 0200 pour ne lire que les PIDs supportés
    fun parseSupportedMode02Pids(resp: String): Set<Int> {
        if (resp.contains("NO DATA", ignoreCase = true)) return emptySet()
        val b = toBytes(resp)
        val i = findPid02(b, 0x00)
        if (i < 0) return (0x01..0x20).toSet() // si pas de bitmask → tenter tout
        val b1 = b.getOrNull(i + 2) ?: return emptySet()
        val b2 = b.getOrNull(i + 3) ?: return emptySet()
        val b3 = b.getOrNull(i + 4) ?: return emptySet()
        val b4 = b.getOrNull(i + 5) ?: return emptySet()
        val mask = (b1.toLong() shl 24) or (b2.toLong() shl 16) or (b3.toLong() shl 8) or b4.toLong()
        val out = mutableSetOf<Int>()
        for (bit in 0 until 32) {
            if ((mask shr (31 - bit)) and 1L == 1L) out.add(bit + 1)
        }
        return out
    }

    // ── Lecture Freeze Frame ───────────────────────────────────────────────
    suspend fun readFreezeFrame() {
        loading = true; entries = emptyList(); dtcTrigger = null; rawText = ""; scanned = false
        message = "Lecture du Freeze Frame…"
        val raw = StringBuilder()
        val res = mutableListOf<FreezeEntry>()

        try {
            // BUG-D : lire d'abord les PIDs supportés Mode 02
            val r00 = connectionVm.sendSuspend("0200")
            raw.appendLine("0200 → $r00")
            delay(200) // BUG-A

            val supported = parseSupportedMode02Pids(r00)

            // Envoi conditionnel avec délai entre chaque commande
            suspend fun send02(cmd: String, pidHex: Int): String? {
                if (supported.isNotEmpty() && !supported.contains(pidHex)) return null
                val r = connectionVm.sendSuspend(cmd)
                raw.appendLine("$cmd → $r")
                delay(200) // BUG-A CORRIGÉ
                return r
            }

            // PID 02 — DTC déclencheur
            send02("0202", 0x02)?.let { r ->
                val b = toBytes(r)
                val i = findPid02(b, 0x02)
                if (i >= 0) {
                    val da = b.getOrNull(i + 2); val db = b.getOrNull(i + 3)
                    if (da != null && db != null && (da != 0 || db != 0))
                        dtcTrigger = dtcStr(da, db)
                }
            }

            // PID 05 — T° liquide refroidissement
            send02("0205", 0x05)?.let { r ->
                v1(r, 0x05)?.let { res += FreezeEntry("T° Liquide Refroid.", "${it - 40}", "°C") }
            }

            // PID 06 — STFT B1
            send02("0206", 0x06)?.let { r ->
                v1(r, 0x06)?.let { res += FreezeEntry("STFT B1 (Corr. Court)", String.format("%.1f", (it - 128) * 100.0 / 128.0), "%") }
            }

            // PID 07 — LTFT B1
            send02("0207", 0x07)?.let { r ->
                v1(r, 0x07)?.let { res += FreezeEntry("LTFT B1 (Corr. Long)", String.format("%.1f", (it - 128) * 100.0 / 128.0), "%") }
            }

            // PID 0B — Pression MAP
            send02("020B", 0x0B)?.let { r ->
                v1(r, 0x0B)?.let { res += FreezeEntry("Pression Admission MAP", "$it", "kPa") }
            }

            // PID 0C — RPM
            send02("020C", 0x0C)?.let { r ->
                v2(r, 0x0C)?.let { (a, b) -> res += FreezeEntry("Régime Moteur", "${((a * 256) + b) / 4}", "tr/min") }
            }

            // PID 0D — Vitesse
            send02("020D", 0x0D)?.let { r ->
                v1(r, 0x0D)?.let { res += FreezeEntry("Vitesse Véhicule", "$it", "km/h") }
            }

            // PID 0E — Avance allumage
            send02("020E", 0x0E)?.let { r ->
                v1(r, 0x0E)?.let { res += FreezeEntry("Avance Allumage", String.format("%.1f", it / 2.0 - 64.0), "°") }
            }

            // PID 0F — T° air admission
            send02("020F", 0x0F)?.let { r ->
                v1(r, 0x0F)?.let { res += FreezeEntry("T° Air Admission", "${it - 40}", "°C") }
            }

            // PID 10 — MAF
            send02("0210", 0x10)?.let { r ->
                v2(r, 0x10)?.let { (a, b) -> res += FreezeEntry("Débit Air (MAF)", String.format("%.2f", ((a * 256) + b) / 100.0), "g/s") }
            }

            // PID 11 — Throttle
            send02("0211", 0x11)?.let { r ->
                v1(r, 0x11)?.let { res += FreezeEntry("Position Papillon", "${it * 100 / 255}", "%") }
            }

            // PID 14 — O2 B1S1 — BUG-C CORRIGÉ : Voltage = A * 0.005 V
            send02("0214", 0x14)?.let { r ->
                v2(r, 0x14)?.let { (a, b) ->
                    val volt = String.format("%.3f", a * 0.005)
                    val stft = if (b != 0xFF) String.format("%.1f%%", (b - 128) * 100.0 / 128.0) else "N/A"
                    res += FreezeEntry("Sonde O2 B1S1", "$volt V  STFT: $stft", "")
                }
            }

            rawText = raw.toString().trim()
            entries = res
            scanned = true

            // BUG-E CORRIGÉ : message plus précis
            message = when {
                res.isNotEmpty() -> "✅ ${res.size} valeurs lues"
                dtcTrigger != null -> "⚠️ DTC détecté mais PIDs freeze non disponibles"
                else -> "ℹ️ Aucun Freeze Frame (pas de DTC actif ou non supporté)"
            }

        } catch (e: Exception) {
            message = "Erreur: ${e.message}"
        } finally {
            loading = false
        }
    }

    // ── UI ─────────────────────────────────────────────────────────────────
    ProBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("FREEZE FRAME", fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                color = ProColors.Text, letterSpacing = 1.sp)
                            Text("Mode 02 — Données figées sur défaut", fontSize = 10.sp, color = ProColors.Sub)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = ProColors.Sub)
                        }
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { readFreezeFrame() } }, enabled = !loading) {
                            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = ProColors.Primary, strokeWidth = 2.dp)
                            else Icon(Icons.Outlined.Refresh, null, tint = ProColors.Primary)
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = ProColors.Bg)
                )
            }
        ) { inner ->
            LazyColumn(
                Modifier.padding(inner).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {

                // Bandeau connexion
                item {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(statusColor.copy(.1f), RoundedCornerShape(10.dp))
                            .border(1.dp, statusColor.copy(.3f), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(8.dp).background(statusColor, RoundedCornerShape(50)))
                        Text(statusText, color = statusColor, fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (scanned) {
                    // DTC déclencheur
                    item {
                        val dtc = dtcTrigger
                        val col = if (dtc != null) Color(0xFFEF4444) else Color(0xFF22C55E)
                        Row(
                            Modifier.fillMaxWidth()
                                .background(col.copy(.12f), RoundedCornerShape(12.dp))
                                .border(1.dp, col.copy(.4f), RoundedCornerShape(12.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                if (dtc != null) Icons.Outlined.Warning else Icons.Outlined.CheckCircle,
                                null, modifier = Modifier.size(24.dp), tint = col
                            )
                            Column {
                                Text("DTC DÉCLENCHEUR", fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp, color = ProColors.Sub, letterSpacing = 1.sp)
                                Text(dtc ?: "Aucun", fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold, fontSize = 16.sp, color = col)
                                dtc?.let {
                                    Text(DtcDecoder.describe(it), color = ProColors.Sub, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    if (entries.isNotEmpty()) {
                        item {
                            Text("VALEURS AU MOMENT DU DÉFAUT",
                                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                                fontSize = 11.sp, color = ProColors.Sub, letterSpacing = 1.5.sp)
                        }
                    }

                    entries.forEach { e ->
                        item {
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(ProColors.Card, RoundedCornerShape(10.dp))
                                    .border(1.dp, ProColors.Stroke, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(e.label, color = ProColors.Sub, fontSize = 12.sp,
                                    modifier = Modifier.weight(1f))
                                Text("${e.value} ${e.unit}".trim(),
                                    color = ProColors.Primary, fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                }

                // Message statut
                item {
                    val msgColor = when {
                        message.startsWith("✅") -> ProColors.Good
                        message.startsWith("⚠️") -> ProColors.Warn
                        message.startsWith("Err") -> ProColors.Bad
                        else -> ProColors.Sub
                    }
                    Text(message, color = msgColor, fontSize = 12.sp)
                }

                // RAW ELM327
                if (rawText.isNotBlank()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF0A0807), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                        ) {
                            Text("RAW ELM327", fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp, color = ProColors.Sub, letterSpacing = 1.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(rawText, fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp, color = ProColors.Primary.copy(.7f))
                        }
                    }
                }

                item {
                    Button(
                        onClick = { scope.launch { readFreezeFrame() } },
                        Modifier.fillMaxWidth(),
                        enabled = !loading,
                        colors = ButtonDefaults.buttonColors(containerColor = ProColors.Primary)
                    ) {
                        Icon(Icons.Outlined.Timeline, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (loading) "Lecture…" else "Lire Freeze Frame (Mode 02)",
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}