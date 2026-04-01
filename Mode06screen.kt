package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  Mode06Screen — AUDIT 4 — VERSION FINALE
//
//  BUG-M1 : parseMode06Response travaillait en string hex sans espaces
//           (replace([^0-9A-Fa-f], "")). Sur CAN multi-ECU, plusieurs
//           réponses peuvent être concaténées : "46 01 81... 46 01 82..."
//           → indexOf("4601") trouve toujours la première → données fausses.
//           Fix : parser par liste de bytes, cherche [0x46, tid].
//
//  BUG-M2 : scan() ne mettait pas de délai entre les 34 commandes Mode 06
//           → sur BT, l'ECU était submergé → NO DATA sur tout.
//           Fix : delay(150ms) entre chaque commande.
//
//  BUG-M3 : Mode 06 sur CAN renvoie souvent plusieurs réponses par TID
//           (une par moniteur du TID). L'ancien code ne gardait que la 1ère.
//           Fix : parseAll06Response retourne une liste de résultats.
//
//  BUG-M4 : Le bitmask de 0600 était sur 3 bytes (FF FF FF) alors que la
//           spec SAE J1979 définit 4 bytes pour Mode 06.
//           Fix : parser 4 bytes du bitmask.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Mode06Result(
    val tid: Int,
    val mid: Int,
    val value: Int,
    val min: Int,
    val max: Int,
    val pass: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Mode06Screen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    val scope = rememberCoroutineScope()

    var loading  by remember { mutableStateOf(false) }
    var results  by remember { mutableStateOf<List<Mode06Result>>(emptyList()) }
    var rawLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var scanned  by remember { mutableStateOf(false) }
    var showRaw  by remember { mutableStateOf(false) }

    val statusText = when {
        connectionVm.isWifiConnected -> "Wi-Fi connecté"
        connectionVm.isBtConnected   -> "Bluetooth connecté"
        connectionVm.isDemoMode      -> "Mode démo"
        else                         -> "Non connecté"
    }
    val statusColor = when {
        connectionVm.isWifiConnected || connectionVm.isBtConnected -> ProColors.Good
        connectionVm.isDemoMode -> ProColors.Warn
        else -> ProColors.Bad
    }

    val tidNames = mapOf(
        0x01 to "O2 Sonde B1S1 — tension min",       0x02 to "O2 Sonde B1S2 — tension min",
        0x03 to "O2 Sonde B2S1 — tension min",       0x04 to "O2 Sonde B2S2 — tension min",
        0x05 to "O2 Sonde B1S1 — tension max",       0x06 to "O2 Sonde B1S2 — tension max",
        0x07 to "O2 Sonde B2S1 — tension max",       0x08 to "O2 Sonde B2S2 — tension max",
        0x09 to "O2 Sonde — délai commutation",      0x0A to "O2 Sonde B1S1 — temps réponse",
        0x0B to "O2 Sonde B1S2 — temps réponse",     0x0C to "Catalyseur B1 — efficacité O2",
        0x0D to "EVAP — pression 0.020 po.",          0x0E to "EVAP — flux purge",
        0x0F to "EVAP — fuite 0.040 po.",             0x10 to "EGR — débit différentiel",
        0x11 to "Air secondaire — débit",             0x12 to "Dépression EVAP",
        0x13 to "O2 Sonde — temps chauffe",           0x14 to "Catalyseur B1 — temp. efficacité",
        0x15 to "Catalyseur B2 — temp. efficacité",  0x16 to "O2 Sonde — tension ralenti B1S1",
        0x17 to "O2 Sonde — tension ralenti B2S1",   0x18 to "EVAP — pression 0.090 po.",
        0x19 to "MAF — débit calculé",               0x1A to "Turbo — pression suralimentation",
        0x1B to "Sonde IAT — signal",                0x1C to "Sonde ECT — signal",
        0x1D to "Sonde MAP — signal",                0x1E to "MAF — débit max",
        0x1F to "Carburant — pression rail",         0x21 to "Catalyseur B1 — O2 stocké",
        0x22 to "Catalyseur B2 — O2 stocké"
    )

    // BUG-M1 CORRIGÉ : parser par liste de bytes
    fun toBytes(resp: String): List<Int> =
        resp.uppercase()
            .replace(Regex("\\d+:"), " ")
            .replace(Regex("[^0-9A-F]"), " ").trim()
            .split(Regex("\\s+")).filter { it.length == 2 }
            .mapNotNull { it.toIntOrNull(16) }

    // BUG-M3 CORRIGÉ : retourne TOUS les résultats pour un TID donné
    fun parseAllMode06(resp: String, tid: Int): List<Mode06Result> {
        if (resp.contains("NO DATA", ignoreCase = true)) return emptyList()
        if (resp.contains("TIMEOUT", ignoreCase = true)) return emptyList()

        val bytes = toBytes(resp)
        val results = mutableListOf<Mode06Result>()
        var i = 0

        while (i < bytes.size - 1) {
            // Cherche [0x46, tid]
            if (bytes[i] == 0x46 && bytes[i + 1] == tid) {
                // Structure : [0x46][TID][MID][ValH][ValL][MinH][MinL][MaxH][MaxL]
                if (i + 8 < bytes.size) {
                    val mid   = bytes[i + 2]
                    val value = (bytes[i + 3] shl 8) or bytes[i + 4]
                    val min   = (bytes[i + 5] shl 8) or bytes[i + 6]
                    val max   = (bytes[i + 7] shl 8) or bytes[i + 8]
                    val pass  = value in min..max
                    results.add(Mode06Result(tid, mid, value, min, max, pass))
                    i += 9  // sauter ce résultat complet
                } else {
                    i++
                }
            } else {
                i++
            }
        }
        return results
    }

    // BUG-M4 CORRIGÉ : bitmask 4 bytes pour 0600
    fun parseSupportedTids(resp: String): Set<Int> {
        if (resp.contains("NO DATA", ignoreCase = true)) return (0x01..0x22).toSet()
        val bytes = toBytes(resp)
        var i = 0
        while (i < bytes.size - 1) {
            if (bytes[i] == 0x46 && bytes[i + 1] == 0x00) {
                // 4 bytes de masque après [0x46, 0x00]
                if (i + 5 >= bytes.size) return (0x01..0x22).toSet()
                val b1 = bytes[i + 2]; val b2 = bytes[i + 3]
                val b3 = bytes[i + 4]; val b4 = bytes[i + 5]
                val mask = (b1.toLong() shl 24) or (b2.toLong() shl 16) or
                        (b3.toLong() shl  8) or  b4.toLong()
                val out = mutableSetOf<Int>()
                for (bit in 0 until 32) {
                    if ((mask shr (31 - bit)) and 1L == 1L) out.add(bit + 1)
                }
                return out.ifEmpty { (0x01..0x22).toSet() }
            }
            i++
        }
        return (0x01..0x22).toSet()
    }

    // BUG-M2 CORRIGÉ : delay(150) entre chaque commande
    suspend fun scan() {
        loading = true; errorMsg = null; results = emptyList(); rawLines = emptyList()
        try {
            val allResults = mutableListOf<Mode06Result>()
            val allRaw     = mutableListOf<String>()

            val resp00 = connectionVm.sendSuspend("0600")
            allRaw.add("0600 → $resp00")
            delay(150)

            val supportedTids = parseSupportedTids(resp00)
            val tidsToScan = supportedTids.filter { it in 0x01..0x22 }.sorted()

            for (tid in tidsToScan) {
                val cmd  = "06" + tid.toString(16).padStart(2, '0').uppercase()
                val resp = connectionVm.sendSuspend(cmd)
                allRaw.add("$cmd → $resp")
                delay(150) // BUG-M2

                val parsed = parseAllMode06(resp, tid)
                allResults.addAll(parsed)
            }

            results  = allResults
            rawLines = allRaw
            scanned  = true

            if (allResults.isEmpty())
                errorMsg = "Aucun test Mode 06 disponible sur ce véhicule.\n" +
                        "Ce mode est disponible surtout sur les protocoles J1850 et ISO.\n" +
                        "Sur CAN ISO-TP, il peut nécessiter ATCM ou des outils avancés."
        } catch (e: Exception) {
            errorMsg = "Erreur: ${e.message}"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { scope.launch { scan() } }

    val passCount = results.count { it.pass }
    val failCount = results.count { !it.pass }

    ProBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier.size(28.dp)
                                    .background(Color(0xFF3B82F6).copy(alpha = 0.18f), RoundedCornerShape(7.dp))
                                    .border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.4f), RoundedCornerShape(7.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Science, null,
                                    tint = Color(0xFF3B82F6), modifier = Modifier.size(16.dp))
                            }
                            Column {
                                Text("TESTS MODE 06", fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                    color = ProColors.Text, letterSpacing = 1.sp)
                                Text("On-Board Monitoring Tests", fontSize = 10.sp,
                                    color = ProColors.Sub, fontFamily = FontFamily.Monospace)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.Outlined.ArrowBack, null, tint = ProColors.Sub)
                        }
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { scan() } }, enabled = !loading) {
                            if (loading) CircularProgressIndicator(modifier = Modifier.size(20.dp),
                                color = ProColors.Primary, strokeWidth = 2.dp)
                            else Icon(Icons.Outlined.Refresh, null, tint = ProColors.Primary)
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = ProColors.Bg)
                )
            }
        ) { inner ->
            LazyColumn(
                modifier = Modifier.padding(inner).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(statusColor.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                            .border(1.dp, statusColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                        Text(statusText, color = statusColor, fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (scanned && results.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Mode06SummaryBox(Modifier.weight(1f), "RÉUSSI", passCount,
                                Color(0xFF22C55E), Icons.Outlined.CheckCircle)
                            Mode06SummaryBox(Modifier.weight(1f), "ÉCHOUÉ", failCount,
                                if (failCount > 0) Color(0xFFEF4444) else ProColors.Sub,
                                if (failCount > 0) Icons.Outlined.Cancel else Icons.Outlined.RemoveCircleOutline)
                            Mode06SummaryBox(Modifier.weight(1f), "TOTAL", results.size,
                                ProColors.Primary, Icons.Outlined.Analytics)
                        }
                    }

                    item {
                        Text("RÉSULTATS DES TESTS", fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold, fontSize = 11.sp,
                            color = ProColors.Sub, letterSpacing = 1.5.sp)
                    }

                    items(results) { r ->
                        Mode06ResultCard(r, tidNames[r.tid] ?: "TID 0x${r.tid.toString(16).uppercase()}")
                    }
                }

                errorMsg?.let { err ->
                    item {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF1C1914), RoundedCornerShape(12.dp))
                                .border(1.dp, Color(0xFFFFCC44).copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Info, null,
                                    tint = Color(0xFFFFCC44), modifier = Modifier.size(18.dp))
                                Text("INFO", fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                                    color = Color(0xFFFFCC44), fontWeight = FontWeight.Bold)
                            }
                            Text(err, color = ProColors.Sub, fontSize = 12.sp)
                        }
                    }
                }

                if (rawLines.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF1C1914), RoundedCornerShape(8.dp))
                                .border(1.dp, ProColors.Stroke, RoundedCornerShape(8.dp))
                                .clickable { showRaw = !showRaw }.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("RAW ELM327 (${rawLines.size} lignes)",
                                fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = ProColors.Sub)
                            Icon(
                                if (showRaw) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                null, tint = ProColors.Sub, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (showRaw) {
                        items(rawLines) { line ->
                            Text(line, fontFamily = FontFamily.Monospace, fontSize = 9.sp,
                                color = ProColors.Primary.copy(alpha = 0.7f),
                                modifier = Modifier.padding(horizontal = 4.dp))
                        }
                    }
                }

                item {
                    Button(
                        onClick = { scope.launch { scan() } },
                        modifier = Modifier.fillMaxWidth(), enabled = !loading,
                        colors = ButtonDefaults.buttonColors(containerColor = ProColors.Primary)
                    ) {
                        Icon(Icons.Outlined.Science, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (loading) "Tests en cours..." else "Lancer les tests Mode 06",
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Mode06SummaryBox(
    modifier: Modifier,
    label: String,
    count: Int,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Box(
        modifier.background(Color(0xFF1C1914), RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(28.dp))
            Text(label, fontFamily = FontFamily.Monospace, fontSize = 9.sp,
                color = ProColors.Sub, letterSpacing = 1.sp)
            Text("$count", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                fontSize = 22.sp, color = color)
        }
    }
}

@Composable
private fun Mode06ResultCard(r: Mode06Result, name: String) {
    val passColor = Color(0xFF22C55E); val failColor = Color(0xFFEF4444)
    val mainColor = if (r.pass) passColor else failColor
    val range = (r.max - r.min).coerceAtLeast(1)
    val pct   = ((r.value - r.min).toFloat() / range).coerceIn(0f, 1f)

    Column(
        Modifier.fillMaxWidth()
            .background(if (r.pass) Color(0xFF0D2B1A) else Color(0xFF2B0D0D), RoundedCornerShape(12.dp))
            .border(1.dp, mainColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.background(mainColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                    .border(1.dp, mainColor.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("TID ${r.tid.toString(16).padStart(2,'0').uppercase()} · MID ${r.mid.toString(16).padStart(2,'0').uppercase()}",
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    fontSize = 10.sp, color = mainColor)
            }
            Text(name, color = ProColors.Text, fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp, modifier = Modifier.weight(1f))
            Box(
                Modifier.background(mainColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(if (r.pass) "PASS ✓" else "FAIL ✗",
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    fontSize = 10.sp, color = mainColor)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("MIN" to r.min, "VALEUR" to r.value, "MAX" to r.max).forEach { (lbl, v) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(lbl, fontFamily = FontFamily.Monospace, fontSize = 8.sp, color = ProColors.Sub)
                    Text("$v", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                        fontSize = if (lbl == "VALEUR") 16.sp else 11.sp,
                        color = if (lbl == "VALEUR") mainColor else ProColors.Sub)
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(6.dp).background(ProColors.Stroke, RoundedCornerShape(3.dp))) {
            Box(Modifier.fillMaxWidth(pct).height(6.dp).background(mainColor, RoundedCornerShape(3.dp)))
        }
    }
}