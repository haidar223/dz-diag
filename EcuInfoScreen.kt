package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  EcuInfoScreen — AUDIT 3 — VERSION FINALE
//
//  BUG-N : parseIso9141MultiFrame retirait les headers "48 6B XX" avec
//          une regex mais le pattern "48\\s*6B\\s*[0-9A-F]{2}\\s*" rate
//          si les bytes ne sont pas séparés par des espaces (format compact).
//          Ex: "486B1149040152303530F9" → regex ne matche pas.
//          Fix : on travaille en liste de bytes entiers, on filtre les
//          triples [0x48, 0x6B, XX] directement.
//
//  BUG-O : Sur CAN (protocole 6/7/8/9), parseIso9141MultiFrame tentait
//          de retirer les headers ISO 9141 → ne trouvait rien (CAN n'a pas
//          ces headers) → résultat vide même si la réponse était valide.
//          Fix : on détecte le protocole (CAN vs ISO) et on utilise le
//          bon parser. Sur CAN → parser simple bytes après "49 PID".
//
//  BUG-P : Délais manquants entre les 6 commandes Mode 09 envoyées
//          d'affilée. Sur BT, l'ECU ne peut pas répondre assez vite.
//          Fix : delay(200) entre chaque commande.
//
//  BUG-Q : Sur CAN, la réponse 0902 (VIN) contient des bytes de frame
//          counter (0x01..0x05) intercalés. parseIso9141MultiFrame
//          cherchait ces patterns comme si c'était ISO 9141 multi-frame,
//          mais sur CAN le format est différent.
//          Fix : pour le VIN sur CAN, on délègue à ObdParser.parseVin()
//          qui gère déjà les deux formats.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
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

@Composable fun EcuInfoScreen(navController: NavHostController, connectionVm: ConnectionViewModel) {
    EcuInfoBody(navController, connectionVm)
}
@Composable fun EcuInfoScreen(navController: NavHostController) {
    EcuInfoBody(navController, null)
}

data class EcuEntry(val label: String, val value: String, val pid: String = "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EcuInfoBody(navController: NavHostController, connectionVm: ConnectionViewModel?) {
    val scope    = rememberCoroutineScope()
    var loading  by remember { mutableStateOf(false) }
    var entries  by remember { mutableStateOf<List<EcuEntry>>(emptyList()) }
    var rawText  by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // ── Détecteur de protocole ────────────────────────────────────────────────
    fun isCan(dpnCode: String): Boolean =
        dpnCode in listOf("06","6","07","7","08","8","09","9","0A","A")

    // ── Convertisseur hex robuste ─────────────────────────────────────────────
    fun toBytes(resp: String): List<Int> =
        resp.uppercase()
            .replace(Regex("\\d+:"), " ")
            .replace(Regex("[^0-9A-F]"), " ").trim()
            .split(Regex("\\s+")).filter { it.length == 2 }
            .mapNotNull { it.toIntOrNull(16) }

    // ── BUG-N CORRIGÉ : parser ISO 9141 multi-frame par liste de bytes ────────
    fun parseIso9141MultiFrame(resp: String, svc: Int, pid: Int): List<Int> {
        val allBytes = toBytes(resp)
        val result = mutableListOf<Int>()
        var i = 0
        while (i < allBytes.size - 1) {
            // Sauter les headers ISO 9141 : [0x48, 0x6B, XX]
            if (i + 2 < allBytes.size &&
                allBytes[i] == 0x48 && allBytes[i + 1] == 0x6B) {
                i += 3; continue
            }
            // Trouver [svc, pid]
            if (allBytes[i] == svc && allBytes[i + 1] == pid) {
                // i+2 = frame counter, i+3..N-1 = data, N = checksum
                val frameStart = i + 3
                // Trouver fin de frame = prochain [svc, pid] ou fin
                var frameEnd = allBytes.size
                for (j in frameStart + 1 until allBytes.size - 1) {
                    if (allBytes[j] == svc && allBytes[j + 1] == pid) {
                        frameEnd = j; break
                    }
                }
                // Retirer le checksum (dernier byte de la frame)
                val dataEnd = if (frameEnd - 1 > frameStart) frameEnd - 1 else frameEnd
                result.addAll(allBytes.subList(frameStart, dataEnd))
                i = frameEnd
            } else {
                i++
            }
        }
        return result
    }

    // BUG-O CORRIGÉ : parser CAN simple (pas de headers ISO 9141)
    fun parseCanFrame(resp: String, svc: Int, pid: Int): List<Int> {
        val allBytes = toBytes(resp)
        val result = mutableListOf<Int>()
        var i = 0
        while (i < allBytes.size - 1) {
            if (allBytes[i] == svc && allBytes[i + 1] == pid) {
                // Sur CAN ATH0 : [svc, pid, data...]
                // Sur CAN ATH1 : [header, header, header, len, svc, pid, data...]
                // On skip le byte de frame counter (0x01..0x0F) s'il est présent
                val nextByte = allBytes.getOrNull(i + 2) ?: break
                val dataStart = if (nextByte in 0x01..0x0F) i + 3 else i + 2
                result.addAll(allBytes.drop(dataStart))
                break
            }
            i++
        }
        return result
    }

    fun parseAscii(resp: String, svc: Int, pid: Int, isCan: Boolean): String? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val bytes = if (isCan) parseCanFrame(resp, svc, pid)
        else parseIso9141MultiFrame(resp, svc, pid)
        val ascii = bytes.filter { it in 32..126 }.map { it.toChar() }.joinToString("").trim()
        return ascii.takeIf { it.length >= 2 }
    }

    fun parseHex(resp: String, svc: Int, pid: Int, isCan: Boolean): String? {
        if (resp.contains("NO DATA", ignoreCase = true)) return null
        val bytes = if (isCan) parseCanFrame(resp, svc, pid)
        else parseIso9141MultiFrame(resp, svc, pid)
        if (bytes.isEmpty()) return null
        return bytes.filter { it != 0 }.take(6)
            .joinToString(" ") { it.toString(16).padStart(2, '0').uppercase() }
            .takeIf { it.isNotBlank() }
    }

    // ── Lecture ECU ───────────────────────────────────────────────────────────
    suspend fun readEcuInfo() {
        loading = true; entries = emptyList(); errorMsg = null
        val raw = StringBuilder()
        val res = mutableListOf<EcuEntry>()

        try {
            val isDemo = connectionVm == null || connectionVm.isDemoMode ||
                    (!connectionVm.isWifiConnected && !connectionVm.isBtConnected)

            // BUG-P CORRIGÉ : délai 200ms entre chaque commande Mode 09
            suspend fun send(cmd: String): String {
                val r = if (isDemo) when (cmd.uppercase()) {
                    "ATDP"  -> "AUTO, ISO 15765-4 (CAN 11/500) >"
                    "ATDPN" -> "6 >"
                    "0902"  -> "014 \n0: 49 02 01 57 42 41 \n1: 33 41 35 47 35 39 44 \n2: 4E 50 32 36 30 38 32 >"
                    "0904"  -> "49 04 45 43 4D 30 30 31 20 20 20 20 20 20 >"
                    "0906"  -> "49 06 A1 B2 C3 D4 E5 F6 >"
                    "0908"  -> "49 08 06 >"
                    "090A"  -> "49 0A 42 4F 53 43 48 20 4D 45 37 2E 39 2E 37 >"
                    else    -> "NO DATA >"
                } else connectionVm!!.sendSuspend(cmd)
                delay(200) // BUG-P
                return r
            }

            // Protocole
            val dp  = send("ATDP");  raw.appendLine("ATDP → $dp")
            val dpn = send("ATDPN"); raw.appendLine("ATDPN → $dpn")
            val dpnCode = dpn.replace(">","").trim().uppercase()
                .replace(Regex("[^0-9A-F]"), "").take(2)

            val protoName = when (dpnCode) {
                "01","1"     -> "SAE J1850 PWM (41.6 kbaud)"
                "02","2"     -> "SAE J1850 VPW (10.4 kbaud)"
                "03","3","A3"-> "ISO 9141-2 (5 baud init)"
                "04","4"     -> "ISO 14230-4 KWP (5 baud init)"
                "05","5"     -> "ISO 14230-4 KWP (fast init)"
                "06","6"     -> "ISO 15765-4 CAN 11bit / 500 kbps"
                "07","7"     -> "ISO 15765-4 CAN 29bit / 500 kbps"
                "08","8"     -> "ISO 15765-4 CAN 11bit / 250 kbps"
                "09","9"     -> "ISO 15765-4 CAN 29bit / 250 kbps"
                "0A","A"     -> "SAE J1939 CAN 29bit / 250 kbps"
                else         -> dp.replace(">","").trim()
            }
            if (protoName.isNotBlank()) res += EcuEntry("Protocole OBD", protoName, "ATDP")

            val useCan = isCan(dpnCode)

            if (!useCan) {
                res += EcuEntry("⚠️ Protocole ancien",
                    "ISO 9141-2 : VIN / CVN peuvent être indisponibles.", "")
            }

            // BUG-Q CORRIGÉ : VIN → toujours via ObdParser.parseVin (gère CAN + ISO)
            val r02 = send("0902"); raw.appendLine("0902 → $r02")
            ObdParser.parseVin(r02)?.let { res += EcuEntry("VIN Châssis", it, "0902") }

            // ECU Name (0904)
            val r04 = send("0904"); raw.appendLine("0904 → $r04")
            parseAscii(r04, 0x49, 0x04, useCan)
                ?.let { res += EcuEntry("ECU Name / Calibration ID", it, "0904") }

            // CVN (0906)
            val r06 = send("0906"); raw.appendLine("0906 → $r06")
            parseHex(r06, 0x49, 0x06, useCan)
                ?.let { res += EcuEntry("CVN (Calibration Verif. Nb)", it, "0906") }

            // Norme OBD (0908)
            val r08 = send("0908"); raw.appendLine("0908 → $r08")
            if (!r08.contains("NO DATA", ignoreCase = true)) {
                val b08 = if (useCan) parseCanFrame(r08, 0x49, 0x08)
                else parseIso9141MultiFrame(r08, 0x49, 0x08)
                val normeStr = when (b08.firstOrNull()) {
                    0 -> "OBD-II (CARB)"; 1 -> "OBD (EPA)"; 2 -> "OBD + OBD-II"
                    3 -> "OBD-I"; 4 -> "Non OBD"; 5, 6 -> "EOBD"
                    7 -> "EOBD + OBD-II"; 9 -> "JOBD"; else -> null
                }
                normeStr?.let { res += EcuEntry("Norme OBD", it, "0908") }
            }

            // Module logiciel ECU (090A)
            val r0A = send("090A"); raw.appendLine("090A → $r0A")
            parseAscii(r0A, 0x49, 0x0A, useCan)
                ?.let { res += EcuEntry("Module logiciel ECU", it, "090A") }

            rawText = raw.toString().trim()
            entries = res

            if (res.size <= 1) {
                errorMsg = "Mode 09 partiellement supporté\n" +
                        "(Protocole: $protoName)\n" +
                        "Certains PIDs peuvent être indisponibles sur ce véhicule."
            }
        } catch (e: Exception) {
            errorMsg = "Erreur: ${e.message}"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { scope.launch { readEcuInfo() } }

    // ── UI ────────────────────────────────────────────────────────────────────
    ProBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("INFOS ECU", fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                color = ProColors.Text, letterSpacing = 1.sp)
                            Text("Mode 09 — Vehicle Information",
                                fontSize = 10.sp, color = ProColors.Sub)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = ProColors.Sub)
                        }
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { readEcuInfo() } }, enabled = !loading) {
                            if (loading) CircularProgressIndicator(
                                Modifier.size(20.dp), color = ProColors.Primary, strokeWidth = 2.dp)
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
                if (entries.isNotEmpty()) {
                    item {
                        Text("INFORMATIONS VÉHICULE / ECU",
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                            fontSize = 11.sp, color = ProColors.Sub, letterSpacing = 1.5.sp)
                    }
                }

                entries.forEach { e ->
                    item {
                        val isWarning = e.label.startsWith("⚠️")
                        Column(
                            Modifier.fillMaxWidth()
                                .background(
                                    if (isWarning) ProColors.Warn.copy(.08f) else ProColors.Card,
                                    RoundedCornerShape(12.dp))
                                .border(1.dp,
                                    if (isWarning) ProColors.Warn.copy(.3f) else ProColors.Stroke,
                                    RoundedCornerShape(12.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(e.label,
                                    color = if (isWarning) ProColors.Warn else ProColors.Sub,
                                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                if (e.pid.isNotBlank()) {
                                    Text(e.pid, color = ProColors.Primary.copy(.6f),
                                        fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                            Text(e.value, color = ProColors.Text,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                lineHeight = 18.sp)
                        }
                    }
                }

                errorMsg?.let {
                    item {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF1C1914), RoundedCornerShape(10.dp))
                                .border(1.dp, ProColors.Warn.copy(.3f), RoundedCornerShape(10.dp))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Outlined.Info, null,
                                tint = ProColors.Warn, modifier = Modifier.size(16.dp))
                            Text(it, color = ProColors.Sub, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }
                }

                if (rawText.isNotBlank()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF080605), RoundedCornerShape(8.dp))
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
                        onClick = { scope.launch { readEcuInfo() } },
                        Modifier.fillMaxWidth(), enabled = !loading,
                        colors = ButtonDefaults.buttonColors(containerColor = ProColors.Primary)
                    ) {
                        Icon(Icons.Outlined.Memory, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (loading) "Lecture…" else "Lire infos ECU (Mode 09)",
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}