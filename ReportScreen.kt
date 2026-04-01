package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  ReportScreen — AUDIT 4 — VERSION FINALE
//
//  BUG-R1 : La date du rapport était figée au moment de la composition
//           (remember { Date() }). Si l'écran restait ouvert longtemps,
//           la date n'était pas mise à jour.
//           Fix : date calculée au moment de buildCsv().
//
//  BUG-R2 : Le rapport CSV ne contenait pas les descriptions des DTC.
//           Pour une utilisation réelle, les codes seuls ne sont pas
//           suffisants. Fix : ajout des descriptions DtcDecoder.describe().
//
//  BUG-R3 : Le rapport ne rechargeait pas les DTC de DtcStore si l'écran
//           était ouvert AVANT d'aller sur l'écran DTC.
//           Fix : recharge les DTC à chaque composition.
//
//  BUG-R4 : Le snapshot des mesures Live Data était 0 si liveVm.isRunning=false
//           Fix : indicateur clair "Live Data non démarré".
//
//  BUG-R5 : Le rapport CSV manquait de champs importants : MAF, Voltage,
//           Throttle, VIN. Fix : CSV enrichi.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel,
    liveVm: LiveDataViewModel
) {
    val context = LocalContext.current
    val scroll  = rememberScrollState()

    val mode = when {
        connectionVm.isWifiConnected -> "Wi-Fi"
        connectionVm.isBtConnected   -> "Bluetooth"
        connectionVm.isDemoMode      -> "Démo"
        else                         -> "Non connecté"
    }

    var rpmSnap    by remember { mutableStateOf(liveVm.rpm) }
    var speedSnap  by remember { mutableStateOf(liveVm.speed) }
    var tempSnap   by remember { mutableStateOf(liveVm.coolant) }
    var throttleSnap by remember { mutableStateOf(liveVm.throttle) }
    var mafSnap    by remember { mutableStateOf(liveVm.maf) }
    var voltSnap   by remember { mutableStateOf(liveVm.voltage) }

    // BUG-R3 CORRIGÉ : recharge DTC à chaque entrée dans l'écran
    var dtcList by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        dtcList = if (connectionVm.isDemoMode && DtcStore.lastDtcs.isEmpty()) {
            listOf("P0133", "P0300")
        } else {
            DtcStore.lastDtcs
        }
        // Snapshot live si disponible
        if (liveVm.rpm > 0 || liveVm.speed > 0) {
            rpmSnap     = liveVm.rpm
            speedSnap   = liveVm.speed
            tempSnap    = liveVm.coolant
            throttleSnap = liveVm.throttle
            mafSnap     = liveVm.maf
            voltSnap    = liveVm.voltage
        }
    }

    // BUG-R1 + R2 + R5 CORRIGÉS : CSV enrichi avec date live, descriptions, tous les champs
    fun buildCsv(): String {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val sb  = StringBuilder()
        sb.appendLine("DZ-DIAG PRO — Rapport Diagnostic")
        sb.appendLine("GeneratedAt,$now")
        sb.appendLine("Mode,${mode}")
        sb.appendLine()
        sb.appendLine("[MESURES LIVE DATA]")
        sb.appendLine("RPM,${rpmSnap}")
        sb.appendLine("Vitesse_kmh,${speedSnap}")
        sb.appendLine("Temperature_moteur_C,${tempSnap}")
        sb.appendLine("Papillon_%,${throttleSnap ?: "N/A"}")
        sb.appendLine("MAF_g_s,${mafSnap?.let { String.format("%.2f", it) } ?: "N/A"}")
        sb.appendLine("Tension_V,${voltSnap?.let { String.format("%.1f", it) } ?: "N/A"}")
        sb.appendLine()
        sb.appendLine("[CODES DEFAUT DTC]")
        if (dtcList.isEmpty()) {
            sb.appendLine("Aucun,—")
        } else {
            sb.appendLine("Code,Description,Sévérité")
            dtcList.forEach { code ->
                val desc  = DtcDecoder.describe(code).replace(",", ";")
                val sev   = DtcDecoder.severity(code)
                sb.appendLine("$code,$desc,$sev")
            }
        }
        return sb.toString()
    }

    var lastMsg by remember { mutableStateOf("") }

    val createDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) { lastMsg = "❌ Export annulé."; return@rememberLauncherForActivityResult }
        try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(buildCsv().toByteArray(Charsets.UTF_8))
            }
            lastMsg = "✅ CSV exporté avec succès."
        } catch (e: Exception) {
            lastMsg = "❌ Erreur export: ${e.message}"
        }
    }

    ProBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("RAPPORT", fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                color = ProColors.Text, letterSpacing = 1.sp)
                            Text("Export diagnostic complet", fontSize = 10.sp, color = ProColors.Sub)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.Outlined.ArrowBack, null, tint = ProColors.Sub)
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = ProColors.Bg)
                )
            }
        ) { inner ->
            Column(
                modifier = Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .padding(16.dp)
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ── Résumé connexion ─────────────────────────────────────────
                ReportCard(title = "CONNEXION", accent = ProColors.Primary) {
                    val now = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date()) }
                    ReportRow("Date", now)
                    ReportRow("Mode connexion", mode)
                    ReportRow("État", if (connectionVm.isWifiConnected || connectionVm.isBtConnected)
                        "Connecté" else if (connectionVm.isDemoMode) "Démo" else "Hors ligne")
                }

                // ── Mesures Live Data ─────────────────────────────────────────
                // BUG-R4 CORRIGÉ : indicateur si Live Data non démarré
                ReportCard(
                    title = "MESURES LIVE DATA",
                    accent = ProColors.Good,
                    subtitle = if (!liveVm.isRunning) "⚠️ Live Data arrêté — valeurs du dernier scan" else "Live actif"
                ) {
                    ReportRow("RPM",            "$rpmSnap tr/min")
                    ReportRow("Vitesse",        "$speedSnap km/h")
                    ReportRow("T° moteur",      "$tempSnap °C")
                    ReportRow("Papillon",       "${throttleSnap ?: "--"} %")
                    ReportRow("Débit air MAF",  mafSnap?.let { String.format("%.2f g/s", it) } ?: "--")
                    ReportRow("Tension batt.",  voltSnap?.let { String.format("%.1f V", it) } ?: "--")
                }

                // ── DTC ───────────────────────────────────────────────────────
                ReportCard(
                    title = "CODES DÉFAUT (DTC)",
                    accent = if (dtcList.isEmpty()) ProColors.Good else ProColors.Bad,
                    subtitle = if (dtcList.isEmpty()) "Aucun défaut détecté" else "${dtcList.size} code(s)"
                ) {
                    if (dtcList.isEmpty()) {
                        Text("✅ Aucun DTC — Allez sur l'écran DTC pour scanner.",
                            color = ProColors.Sub, fontSize = 12.sp)
                    } else {
                        dtcList.forEach { code ->
                            val sev   = DtcDecoder.severity(code)
                            val color = when (sev) {
                                "rouge"  -> ProColors.Bad
                                "orange" -> ProColors.Warn
                                else     -> ProColors.Accent
                            }
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(color.copy(.08f), RoundedCornerShape(8.dp))
                                    .border(1.dp, color.copy(.25f), RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(code, color = color, fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(DtcDecoder.describe(code), color = ProColors.Sub, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // ── Actions ───────────────────────────────────────────────────
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            rpmSnap      = liveVm.rpm
                            speedSnap    = liveVm.speed
                            tempSnap     = liveVm.coolant
                            throttleSnap = liveVm.throttle
                            mafSnap      = liveVm.maf
                            voltSnap     = liveVm.voltage
                            dtcList      = DtcStore.lastDtcs
                            lastMsg      = "✅ Snapshot mis à jour."
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = ProColors.Primary)
                    ) {
                        Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Actualiser", fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                            createDocLauncher.launch("DZ_DIAG_$ts.csv")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC96A1B))
                    ) {
                        Icon(Icons.Outlined.FileDownload, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Exporter CSV", fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold)
                    }
                }

                if (lastMsg.isNotBlank()) {
                    val msgColor = if (lastMsg.startsWith("✅")) ProColors.Good
                    else ProColors.Bad
                    Text(lastMsg, color = msgColor, fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace)
                }

                // ── Liens rapides ─────────────────────────────────────────────
                Text("ACCÈS RAPIDE", color = ProColors.Sub, fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        Triple("DTC", Icons.Outlined.MedicalServices, Routes.DTC),
                        Triple("Live", Icons.Outlined.Speed, Routes.LIVE_PRO),
                        Triple("Freeze", Icons.Outlined.Timeline, Routes.FREEZE)
                    ).forEach { (label, icon, route) ->
                        OutlinedButton(
                            onClick = { navController.navigate(route) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(icon, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(label, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportCard(
    title: String,
    accent: Color = ProColors.Primary,
    subtitle: String = "",
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxWidth()
            .background(ProColors.Card, RoundedCornerShape(12.dp))
            .border(1.dp, accent.copy(.25f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(3.dp).height(14.dp)
                .background(accent, RoundedCornerShape(2.dp)))
            Text(title, color = accent, fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, letterSpacing = 1.sp)
            if (subtitle.isNotBlank()) {
                Text("· $subtitle", color = ProColors.Sub, fontSize = 10.sp)
            }
        }
        content()
    }
}

@Composable
private fun ReportRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = ProColors.Sub, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = ProColors.Text, fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    }
}