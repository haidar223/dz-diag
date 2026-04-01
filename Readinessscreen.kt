package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  ReadinessScreen — VERSION FINALE DEFINITIVE
//
//  BUG RACINE #10 — Parser Moniteurs fragile sur tokens hex courts
//  ─────────────────────────────────────────────────────────────────────────
//  Ancien code : raw.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
//  Puis : hex.indexOf("4101")
//
//  Si l'ELM327 envoie "41 01 00 07 E5 00", après replace :
//    → "4101000 7E500"  ← espace à l'intérieur du token? Non.
//  En réalité ça marche. Mais si l'ELM envoie (ATS1 = avec espaces) :
//    "41 01 00 07 E5 00 >"
//  → retire tout sauf hex → "410100 07E500" → indexOf("4101") TROUVÉ ✓
//
//  Mais si clone envoie "41 1 00 07 E5 00" (token "1" = longueur 1) :
//  → replace retire tout sauf hex → "4 1 1 0 0 0 7 E 5 0 0" non, attend :
//  replace(Regex("[^0-9A-Fa-f]"), "") retire TOUS les non-hex incluant espaces
//  → "41100007E500"
//  → indexOf("4101") dans "41100007E500" → INTROUVABLE ! "411" ≠ "4101"
//
//  FIX : même parseRobustHex() que DtcScreen :
//  normaliser tokens courts → "1" → "01" → flux = "41 01 00 07 E5 00"
//  → bytes = [0x41, 0x01, 0x00, 0x07, 0xE5, 0x00] → séquence [41,01] TROUVÉE
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch

data class ReadinessMonitor(
    val name: String, val nameEn: String, val icon: ImageVector,
    val supported: Boolean, val complete: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadinessScreen(navController: NavHostController, connectionVm: ConnectionViewModel) {

    val scope    = rememberCoroutineScope()
    var loading  by remember { mutableStateOf(false) }
    var rawResp  by remember { mutableStateOf("") }
    var milOn    by remember { mutableStateOf(false) }
    var dtcCount by remember { mutableStateOf(0) }
    var monitors by remember { mutableStateOf<List<ReadinessMonitor>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var scanned  by remember { mutableStateOf(false) }

    val statusText  = when { connectionVm.isWifiConnected -> "Wi-Fi"; connectionVm.isBtConnected -> "Bluetooth"; connectionVm.isDemoMode -> "Démo"; else -> "Non connecté" }
    val statusColor = when { connectionVm.isWifiConnected || connectionVm.isBtConnected -> ProColors.Good; connectionVm.isDemoMode -> ProColors.Warn; else -> ProColors.Bad }

    // ── Parser hex robuste ────────────────────────────────────────────────
    fun parseRobustHex(resp: String): List<Int> {
        val clean = resp.uppercase()
            .replace(Regex("\\b\\d+:"), " ")          // retire "0:", "1:"
            .replace(Regex("[^0-9A-F]"), " ").trim()
        val tokens = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        val stream = tokens.joinToString("") { tok ->
            if (tok.length % 2 == 0) tok else "0$tok" // "1" → "01"
        }
        return stream.chunked(2).mapNotNull { p -> if (p.length == 2) p.toIntOrNull(16) else null }
    }

    // ── Parser Moniteurs ──────────────────────────────────────────────────
    fun parseReadiness(raw: String) {
        rawResp = raw
        if (raw.uppercase().let { it.contains("NO DATA") || it.contains("UNABLE TO CONNECT") }) {
            errorMsg = "Pas de réponse — Contact sur ON ?"; return
        }
        if (raw.uppercase().contains("TIMEOUT")) {
            errorMsg = "Timeout — ECU trop lent ou protocole incompatible"; return
        }

        val bytes = parseRobustHex(raw)
        if (bytes.isEmpty()) { errorMsg = "Réponse vide\n${raw.take(60)}"; return }

        // Cherche [0x41, 0x01] dans le flux de bytes
        var pi = -1
        for (i in 0 until bytes.size - 1) {
            if (bytes[i] == 0x41 && bytes[i + 1] == 0x01) { pi = i + 2; break }
        }

        if (pi < 0) {
            val dbg = bytes.take(12).joinToString(" ") { it.toString(16).padStart(2,'0').uppercase() }
            errorMsg = "PID 0101 introuvable\nBytes reçus: $dbg\n\nVérifiez : contact ON, connexion ELM327, protocole"
            return
        }

        val pl = bytes.drop(pi)
        if (pl.size < 4) { errorMsg = "Données incomplètes (${pl.size}/4 bytes)"; return }

        val byteA = pl[0]; val byteB = pl[1]; val byteC = pl[2]; val byteD = pl[3]
        milOn    = (byteA and 0x80) != 0
        dtcCount =  byteA and 0x7F

        val cont = listOf(
            ReadinessMonitor("Ratés allumage",    "Misfire",     Icons.Outlined.LocalFireDepartment, true, (byteB and 0x04) == 0),
            ReadinessMonitor("Système carburant", "Fuel System", Icons.Outlined.LocalGasStation,     true, (byteB and 0x02) == 0),
            ReadinessMonitor("Composants",        "Components",  Icons.Outlined.Settings,            true, (byteB and 0x01) == 0),
        )
        fun sup(bit: Int) = (byteC and bit) != 0
        fun rdy(bit: Int) = (byteD and bit) == 0

        val nonCont = listOf(
            ReadinessMonitor("Catalyseur",         "Catalyst",    Icons.Outlined.FilterAlt,       sup(0x01), sup(0x01) && rdy(0x01)),
            ReadinessMonitor("Catalyseur chauffé", "Heated Cat",  Icons.Outlined.Whatshot,        sup(0x02), sup(0x02) && rdy(0x02)),
            ReadinessMonitor("Évaporation EVAP",   "EVAP System", Icons.Outlined.Opacity,         sup(0x04), sup(0x04) && rdy(0x04)),
            ReadinessMonitor("Air secondaire",     "Sec. Air",    Icons.Outlined.Air,             sup(0x08), sup(0x08) && rdy(0x08)),
            ReadinessMonitor("A/C réfrigérant",    "A/C Refrig.", Icons.Outlined.AcUnit,          sup(0x10), sup(0x10) && rdy(0x10)),
            ReadinessMonitor("Sonde O2",           "O2 Sensor",   Icons.Outlined.Science,         sup(0x20), sup(0x20) && rdy(0x20)),
            ReadinessMonitor("Réchauffeur O2",     "O2 Heater",   Icons.Outlined.DeviceThermostat,sup(0x40), sup(0x40) && rdy(0x40)),
            ReadinessMonitor("EGR / VVT",          "EGR / VVT",   Icons.Outlined.Loop,            sup(0x80), sup(0x80) && rdy(0x80)),
        )

        monitors = cont + nonCont
        errorMsg = null
        scanned  = true
    }

    suspend fun scan() {
        loading = true; errorMsg = null; scanned = false
        try { parseReadiness(connectionVm.sendSuspend("0101")) }
        catch (e: Exception) { errorMsg = "Erreur: ${e.message}" }
        finally { loading = false }
    }

    LaunchedEffect(Unit) { scope.launch { scan() } }

    ProBackground {
        Scaffold(containerColor = Color.Transparent, topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(28.dp).background(Color(0xFF22C55E).copy(.18f), RoundedCornerShape(7.dp))
                            .border(1.dp, Color(0xFF22C55E).copy(.4f), RoundedCornerShape(7.dp)), Alignment.Center) {
                            Icon(Icons.Outlined.FactCheck, null, tint = Color(0xFF22C55E), modifier = Modifier.size(16.dp))
                        }
                        Column {
                            Text("MONITEURS PRÊTS", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ProColors.Text, letterSpacing = 1.sp)
                            Text("Mode 01 PID 01", fontSize = 10.sp, color = ProColors.Sub, fontFamily = FontFamily.Monospace)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.Outlined.ArrowBack, null, tint = ProColors.Sub) } },
                actions = {
                    IconButton(onClick = { scope.launch { scan() } }, enabled = !loading) {
                        if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = ProColors.Primary, strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.Refresh, null, tint = ProColors.Primary)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = ProColors.Bg)
            )
        }) { inner ->
            LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {

                // Bandeau connexion
                item {
                    Row(Modifier.fillMaxWidth().background(statusColor.copy(.1f), RoundedCornerShape(10.dp))
                        .border(1.dp, statusColor.copy(.3f), RoundedCornerShape(10.dp)).padding(horizontal=12.dp, vertical=8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                        Text(statusText, color = statusColor, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (scanned) {
                    // MIL + DTC count
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                Triple(if (milOn) "ALLUMÉ" else "ÉTEINT", "VOYANT MIL",    if (milOn) Color(0xFFEF4444) else Color(0xFF22C55E)),
                                Triple("$dtcCount DTC${if (dtcCount!=1)"s" else ""}", "CODES DÉFAUT", if (dtcCount>0) Color(0xFFEF4444) else Color(0xFF22C55E))
                            ).forEach { (val_, lbl, col) ->
                                Box(Modifier.weight(1f).background(col.copy(.2f), RoundedCornerShape(12.dp))
                                    .border(1.dp, col.copy(.5f), RoundedCornerShape(12.dp)).padding(14.dp), Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(lbl, fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ProColors.Sub, letterSpacing = 1.sp)
                                        Text(val_, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = col)
                                    }
                                }
                            }
                        }
                    }

                    // Titre
                    item {
                        val rdy = monitors.count { it.supported && it.complete }
                        val tot = monitors.count { it.supported }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("MONITEURS", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = ProColors.Sub, letterSpacing = 1.5.sp)
                            Text("$rdy / $tot PRÊTS", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                                color = if (rdy == tot && tot > 0) Color(0xFF22C55E) else ProColors.Warn)
                        }
                    }

                    items(monitors) { mon ->
                        val (bg, border, col, label, icon) = when {
                            !mon.supported -> Quint(Color(0xFF1C1914), ProColors.Stroke,            ProColors.Sub,          "NON SUPPORTÉ",  Icons.Outlined.RemoveCircleOutline)
                            mon.complete   -> Quint(Color(0xFF0D2B1A), Color(0xFF22C55E).copy(.4f), Color(0xFF22C55E),      "PRÊT ✓",        Icons.Outlined.CheckCircle)
                            else           -> Quint(Color(0xFF2B1A0D), Color(0xFFFFCC44).copy(.4f), Color(0xFFFFCC44),      "EN COURS…",     Icons.Outlined.Schedule)
                        }
                        Row(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp))
                            .border(1.dp, border, RoundedCornerShape(12.dp)).padding(horizontal=14.dp, vertical=10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(40.dp).background(col.copy(.12f), RoundedCornerShape(10.dp))
                                .border(1.dp, col.copy(.25f), RoundedCornerShape(10.dp)), Alignment.Center) {
                                Icon(mon.icon, null, tint = col, modifier = Modifier.size(22.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(mon.name, color = ProColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(mon.nameEn, color = ProColors.Sub, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(icon, null, tint = col, modifier = Modifier.size(14.dp))
                                Text(label, color = col, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                            }
                        }
                    }
                }

                // Erreur
                errorMsg?.let { err ->
                    item {
                        Column(Modifier.fillMaxWidth().background(Color(0xFF1C1410), RoundedCornerShape(12.dp))
                            .border(1.dp, ProColors.Bad.copy(.4f), RoundedCornerShape(12.dp)).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Warning, null, tint = ProColors.Bad, modifier = Modifier.size(18.dp))
                                Text("ERREUR", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = ProColors.Bad, fontWeight = FontWeight.Bold)
                            }
                            Text(err, color = ProColors.Sub, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                    }
                }

                // RAW
                if (rawResp.isNotBlank()) {
                    item {
                        Column(Modifier.fillMaxWidth().background(Color(0xFF0F0D09), RoundedCornerShape(8.dp)).padding(10.dp)) {
                            Text("RAW ELM327", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ProColors.Sub, letterSpacing = 1.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(rawResp, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ProColors.Primary.copy(.8f))
                        }
                    }
                }

                item {
                    Button(onClick = { scope.launch { scan() } }, Modifier.fillMaxWidth(), enabled = !loading,
                        colors = ButtonDefaults.buttonColors(containerColor = ProColors.Primary)) {
                        Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (loading) "Lecture…" else "Lire les moniteurs", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private data class Quint(val a: Color, val b: Color, val c: Color, val d: String, val e: ImageVector)
private operator fun Quint.component1() = a
private operator fun Quint.component2() = b
private operator fun Quint.component3() = c
private operator fun Quint.component4() = d
private operator fun Quint.component5() = e