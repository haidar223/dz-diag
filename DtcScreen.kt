package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  DtcScreen — AVEC INTÉGRATION IA (Pollinations AI)
//
//  NOUVEAUTÉ PRINCIPALE :
//  Bouton "🤖 Analyser avec IA" dans la fiche de chaque DTC.
//  L'IA (Pollinations, gratuit, sans clé) retourne :
//    • Signification détaillée
//    • Système concerné
//    • Niveau d'urgence
//    • Peut-on rouler ?
//    • Causes probables (liste)
//    • Symptômes (liste)
//    • Premières vérifications (liste étapes)
//    • Conseil de réparation
//
//  La réponse IA enrichit la fiche locale — les deux s'affichent côte à côte.
//  Le cache évite de rappeler l'API si on ferme/réouvre la fiche.
// ═══════════════════════════════════════════════════════════════════════════

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Couleur accent IA
private val AiColor = Color(0xFFA855F7)  // violet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DtcScreen(navController: NavHostController, connectionVm: ConnectionViewModel) {

    val scope   = rememberCoroutineScope()
    val scroll  = rememberScrollState()
    val context = LocalContext.current

    var tab           by remember { mutableStateOf(0) }
    var dtcsStored    by remember { mutableStateOf<List<String>>(emptyList()) }
    var dtcsPending   by remember { mutableStateOf<List<String>>(emptyList()) }
    var dtcsPermanent by remember { mutableStateOf<List<String>>(emptyList()) }
    var raw           by remember { mutableStateOf("") }
    var msg           by remember { mutableStateOf("") }
    var loading       by remember { mutableStateOf(false) }
    var askClear      by remember { mutableStateOf(false) }
    var selectedDtc   by remember { mutableStateOf<String?>(null) }

    // Cache IA : evite de rappeler l'API à chaque ouverture
    val aiCache = remember { mutableStateMapOf<String, DtcAiAnalysis>() }

    fun currentList() = when (tab) { 0 -> dtcsStored; 1 -> dtcsPending; else -> dtcsPermanent }

    suspend fun loadDtcs() {
        loading = true; msg = "Lecture des codes…"; raw = ""
        try {
            if (connectionVm.isDemoMode) {
                dtcsStored    = listOf("P0133","P0300","P0420","P0171")
                dtcsPending   = listOf("P0174")
                dtcsPermanent = emptyList()
                raw = "DEMO MODE"; msg = "Mode démo — 4 codes chargés"
                DtcStore.lastDtcs = dtcsStored + dtcsPending
                return
            }
            val r03 = connectionVm.sendSuspend("03"); delay(300)
            val r07 = connectionVm.sendSuspend("07"); delay(300)
            val r0A = connectionVm.sendSuspend("0A")
            raw = "03 → $r03\n\n07 → $r07\n\n0A → $r0A"
            dtcsStored    = parseRobustDtc(r03, 0x43)
            dtcsPending   = parseRobustDtc(r07, 0x47)
            dtcsPermanent = parseRobustDtc(r0A, 0x4A)
            val total = dtcsStored.size + dtcsPending.size + dtcsPermanent.size
            msg = if (total == 0) "✅ Aucun code DTC détecté" else "🔴 $total code(s) détecté(s)"
            DtcStore.lastDtcs = (dtcsStored + dtcsPending + dtcsPermanent).distinct()
        } catch (e: Exception) {
            msg = "❌ Erreur : ${e.message}"
        } finally { loading = false }
    }

    LaunchedEffect(Unit) { loadDtcs() }

    // ── Dialog fiche DTC complète + IA ────────────────────────────────────
    selectedDtc?.let { code ->
        val desc    = DtcDecoder.describe(code)
        val urgency = DtcDecoder.urgency(code)
        val canDrv  = DtcDecoder.canDrive(code)
        val sys     = DtcDecoder.system(code)
        val causes  = DtcDecoder.causes(code)
        val syms    = DtcDecoder.symptoms(code)
        val repair  = DtcDecoder.repairHint(code)
        val sevColor = when (urgency) {
            "CRITIQUE" -> ProColors.Bad; "URGENT" -> ProColors.Warn; else -> Color(0xFF38BDF8)
        }

        // État IA pour ce dialog
        var aiLoading  by remember { mutableStateOf(false) }
        var aiError    by remember { mutableStateOf<String?>(null) }
        var aiAnalysis by remember { mutableStateOf(aiCache[code]) }
        var aiVisible  by remember { mutableStateOf(aiCache.containsKey(code)) }

        suspend fun runAiAnalysis() {
            if (aiCache.containsKey(code)) {
                aiAnalysis = aiCache[code]; aiVisible = true; return
            }
            aiLoading = true; aiError = null
            val result = PollinationsAI.analyzeDtc(
                code        = code,
                description = desc,
                vehicleContext = when {
                    connectionVm.isWifiConnected -> "Connexion Wi-Fi ELM327"
                    connectionVm.isBtConnected   -> "Connexion Bluetooth ELM327"
                    else                         -> "Mode démo"
                }
            )
            aiLoading = false
            result.fold(
                onSuccess = { analysis ->
                    aiAnalysis = analysis
                    aiCache[code] = analysis
                    aiVisible = true
                },
                onFailure = { e ->
                    aiError = "Erreur IA : ${e.message ?: "connexion internet requise"}"
                }
            )
        }

        AlertDialog(
            onDismissRequest = { selectedDtc = null },
            containerColor   = Color(0xFF14110D),
            shape            = RoundedCornerShape(20.dp),
            modifier         = Modifier.fillMaxWidth(),
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Code + badge urgence
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.clip(RoundedCornerShape(8.dp))
                            .background(sevColor.copy(.15f))
                            .border(1.dp, sevColor.copy(.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)) {
                            Text(code, color = sevColor, fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                        }
                        Box(Modifier.clip(RoundedCornerShape(6.dp))
                            .background(sevColor.copy(.2f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(urgency, color = sevColor, fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace)
                        }
                        Spacer(Modifier.weight(1f))
                        // Badge IA si analyse disponible
                        if (aiCache.containsKey(code)) {
                            Box(Modifier.clip(RoundedCornerShape(6.dp))
                                .background(AiColor.copy(.2f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)) {
                                Text("IA ✓", color = AiColor, fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                    Text(desc, color = ProColors.Text, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("🔧 $sys",  color = ProColors.Sub, fontSize = 11.sp)
                        Text(canDrv, color = ProColors.Sub, fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ProColors.Stroke))

                    // ── BOUTON IA ─────────────────────────────────────────
                    if (!aiVisible && !aiLoading) {
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF2D1B4E), Color(0xFF1A0F30))
                                    )
                                )
                                .border(1.dp, AiColor.copy(.5f), RoundedCornerShape(14.dp))
                                .clickable { scope.launch { runAiAnalysis() } }
                                .padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    Modifier.size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AiColor.copy(.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("🤖", fontSize = 22.sp)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Analyser avec IA",
                                        color = AiColor,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        "Pollinations AI • Gratuit • Sans compte",
                                        color = AiColor.copy(.6f),
                                        fontSize = 11.sp
                                    )
                                }
                                Icon(
                                    Icons.Outlined.ChevronRight, null,
                                    tint = AiColor, modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // ── CHARGEMENT IA ────────────────────────────────────
                    if (aiLoading) {
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF1A0F30))
                                .border(1.dp, AiColor.copy(.3f), RoundedCornerShape(14.dp))
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = AiColor,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    "🤖 Analyse IA en cours…",
                                    color = AiColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Pollinations AI • Connexion internet requise",
                                    color = AiColor.copy(.5f),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    // ── ERREUR IA ─────────────────────────────────────────
                    aiError?.let { err ->
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ProColors.Bad.copy(.08f))
                                .border(1.dp, ProColors.Bad.copy(.3f), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Warning, null,
                                        tint = ProColors.Bad, modifier = Modifier.size(16.dp))
                                    Text("Analyse IA impossible", color = ProColors.Bad,
                                        fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(err, color = ProColors.Sub, fontSize = 11.sp)
                                Text(
                                    "Vérifiez votre connexion internet.",
                                    color = ProColors.Sub.copy(.6f), fontSize = 10.sp
                                )
                                TextButton(
                                    onClick = { aiError = null; scope.launch { runAiAnalysis() } },
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text("Réessayer", color = AiColor, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    // ── RÉSULTAT IA ───────────────────────────────────────
                    AnimatedVisibility(
                        visible = aiVisible && aiAnalysis != null,
                        enter = fadeIn() + expandVertically()
                    ) {
                        aiAnalysis?.let { ai ->
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

                                // Header IA
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AiColor.copy(.1f))
                                        .border(1.dp, AiColor.copy(.3f), RoundedCornerShape(10.dp))
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("🤖", fontSize = 16.sp)
                                    Column(Modifier.weight(1f)) {
                                        Text("Analyse Pollinations AI", color = AiColor,
                                            fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        if (ai.urgence.isNotBlank() || ai.systeme.isNotBlank()) {
                                            Text(
                                                buildString {
                                                    if (ai.systeme.isNotBlank())  append("🔧 ${ai.systeme}")
                                                    if (ai.urgence.isNotBlank()) {
                                                        if (isNotEmpty()) append("  •  ")
                                                        append("⚡ ${ai.urgence}")
                                                    }
                                                },
                                                color = AiColor.copy(.7f), fontSize = 10.sp
                                            )
                                        }
                                    }
                                    // Bouton effacer cache
                                    IconButton(
                                        onClick = {
                                            aiCache.remove(code)
                                            aiAnalysis = null
                                            aiVisible  = false
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Outlined.Refresh, null,
                                            tint = AiColor.copy(.5f), modifier = Modifier.size(14.dp))
                                    }
                                }

                                // Signification IA
                                if (ai.signification.isNotBlank()) {
                                    AiSection("📋 SIGNIFICATION", AiColor) {
                                        Text(ai.signification, color = ProColors.Sub,
                                            fontSize = 12.sp, lineHeight = 18.sp)
                                    }
                                }

                                // Peut rouler IA
                                if (ai.peutRouler.isNotBlank()) {
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(sevColor.copy(.08f))
                                            .border(1.dp, sevColor.copy(.2f), RoundedCornerShape(10.dp))
                                            .padding(10.dp)
                                    ) {
                                        Text(ai.peutRouler, color = sevColor,
                                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                            lineHeight = 17.sp)
                                    }
                                }

                                // Causes IA
                                if (ai.causes.isNotEmpty()) {
                                    AiSection("⚠️ CAUSES (IA)", sevColor) {
                                        ai.causes.forEachIndexed { i, c ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text("${i+1}.", color = sevColor, fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = FontFamily.Monospace)
                                                Text(c, color = ProColors.Sub, fontSize = 12.sp,
                                                    lineHeight = 17.sp, modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                // Symptômes IA
                                if (ai.symptomes.isNotEmpty()) {
                                    AiSection("🚗 SYMPTÔMES (IA)", Color(0xFF38BDF8)) {
                                        ai.symptomes.forEach { s ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text("•", color = Color(0xFF38BDF8), fontSize = 12.sp)
                                                Text(s, color = ProColors.Sub, fontSize = 12.sp,
                                                    lineHeight = 17.sp, modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                // Premières vérifications IA
                                if (ai.verifications.isNotEmpty()) {
                                    AiSection("🔍 PREMIÈRES VÉRIFICATIONS", ProColors.Good) {
                                        ai.verifications.forEach { v ->
                                            Row(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(ProColors.Good.copy(.05f))
                                                    .padding(vertical = 4.dp, horizontal = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Outlined.CheckCircleOutline, null,
                                                    tint = ProColors.Good,
                                                    modifier = Modifier.size(14.dp))
                                                Text(v, color = ProColors.Sub, fontSize = 12.sp,
                                                    lineHeight = 17.sp, modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                // Conseil IA
                                if (ai.conseil.isNotBlank()) {
                                    AiSection("🔩 CONSEIL RÉPARATION (IA)", AiColor) {
                                        Text(ai.conseil, color = ProColors.Sub,
                                            fontSize = 12.sp, lineHeight = 18.sp)
                                    }
                                }
                            }
                        }
                    }

                    // ── Données locales (toujours affichées) ──────────────
                    if (!aiVisible) {
                        if (causes.isNotEmpty()) {
                            DtcSection("⚠️ CAUSES PROBABLES", sevColor) {
                                causes.forEach { c ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("•", color = sevColor, fontSize = 12.sp)
                                        Text(c, color = ProColors.Sub, fontSize = 12.sp,
                                            lineHeight = 17.sp)
                                    }
                                }
                            }
                        }
                        if (syms.isNotEmpty()) {
                            DtcSection("🚗 SYMPTÔMES", Color(0xFF38BDF8)) {
                                syms.forEach { s ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("•", color = Color(0xFF38BDF8), fontSize = 12.sp)
                                        Text(s, color = ProColors.Sub, fontSize = 12.sp,
                                            lineHeight = 17.sp)
                                    }
                                }
                            }
                        }
                        if (repair.isNotBlank()) {
                            DtcSection("🔩 CONSEIL RÉPARATION", ProColors.Good) {
                                Text(repair, color = ProColors.Sub, fontSize = 12.sp,
                                    lineHeight = 18.sp)
                            }
                        }
                    }

                    Box(Modifier.fillMaxWidth().height(1.dp).background(ProColors.Stroke))

                    // Liens web
                    Text("RECHERCHER CE CODE", color = ProColors.Sub, fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp,
                        fontFamily = FontFamily.Monospace)

                    val webLinks = listOf(
                        Triple(Icons.Outlined.Search,
                            Pair("Google",        Color(0xFF4285F4)), DtcDecoder.searchUrl(code)),
                        Triple(Icons.Outlined.Article,
                            Pair("OBD-Codes.com", ProColors.Good),   DtcDecoder.detailUrl(code)),
                        Triple(Icons.Outlined.PlayCircle,
                            Pair("YouTube",       ProColors.Bad),    DtcDecoder.youtubeUrl(code))
                    )
                    webLinks.forEach { (icon, lc, url) ->
                        val lbl = lc.first; val col = lc.second
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(col.copy(.08f))
                                .border(1.dp, col.copy(.2f), RoundedCornerShape(10.dp))
                                .clickable {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    )
                                    selectedDtc = null
                                }
                                .padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(icon, null, tint = col, modifier = Modifier.size(16.dp))
                                Text(lbl, color = ProColors.Text,
                                    fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Spacer(Modifier.weight(1f))
                                Icon(Icons.Outlined.OpenInNew, null,
                                    tint = col.copy(.6f), modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedDtc = null }) {
                    Text("Fermer", color = ProColors.Sub)
                }
            }
        )
    }

    // ── Écran principal ───────────────────────────────────────────────────
    ProBackground {
        Scaffold(containerColor = Color.Transparent,
            topBar = {
                Box(Modifier.fillMaxWidth().background(ProColors.Bg)
                    .drawBehind {
                        drawLine(ProColors.Stroke,
                            Offset(0f, size.height), Offset(size.width, size.height), 1f)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.Outlined.ArrowBack, null, tint = ProColors.Sub)
                        }
                        Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                            .background(ProColors.Bad.copy(.18f)), Alignment.Center) {
                            Icon(Icons.Outlined.HealthAndSafety, null,
                                tint = ProColors.Bad, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("DIAGNOSTIC DTC", color = ProColors.Text,
                                fontWeight = FontWeight.ExtraBold, fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                            Text("Mode 03 / 07 / 0A  •  IA Pollinations",
                                color = ProColors.Sub, fontSize = 10.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { scope.launch { loadDtcs() } }, enabled = !loading) {
                            Icon(Icons.Outlined.Refresh, null,
                                tint = if (loading) ProColors.Sub else ProColors.Primary)
                        }
                    }
                }
            }) { inner ->
            Column(Modifier.padding(inner).fillMaxSize().padding(16.dp).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {

                DtcDashboard(dtcsStored.size, dtcsPending.size, dtcsPermanent.size, loading)
                DtcTabRow(tab) { tab = it }

                if (msg.isNotBlank()) {
                    Text(msg, color = when {
                        msg.startsWith("✅") -> ProColors.Good
                        msg.startsWith("❌") -> ProColors.Bad
                        else                -> ProColors.Sub
                    }, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }

                val list = currentList()
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(color = ProColors.Primary, strokeWidth = 2.dp)
                            Text("Lecture des codes défaut…", color = ProColors.Sub, fontSize = 12.sp)
                        }
                    }
                } else if (list.isEmpty()) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0D2B1A))
                        .border(1.dp, ProColors.Good.copy(.3f), RoundedCornerShape(14.dp))
                        .padding(24.dp), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.CheckCircle, null,
                                tint = ProColors.Good, modifier = Modifier.size(40.dp))
                            Text(when(tab) {
                                0 -> "Aucun DTC stocké"
                                1 -> "Aucun code pending"
                                else -> "Aucun code permanent"
                            }, color = ProColors.Good, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Aucun défaut détecté.", color = ProColors.Sub,
                                fontSize = 12.sp, textAlign = TextAlign.Center)
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("🤖", fontSize = 12.sp)
                        Text("Appuie sur un code → fiche complète + analyse IA",
                            color = ProColors.Sub, fontSize = 11.sp)
                    }
                    list.forEach { code ->
                        DtcCodeCard(code = code, hasAiCache = aiCache.containsKey(code)) {
                            selectedDtc = code
                        }
                    }
                }

                // Boutons Scan / Effacer
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .background(ProColors.Card)
                        .border(1.dp, ProColors.Stroke, RoundedCornerShape(12.dp))
                        .clickable(enabled = !loading) { scope.launch { loadDtcs() } }
                        .padding(vertical = 13.dp), Alignment.Center) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Refresh, null,
                                tint = ProColors.Primary, modifier = Modifier.size(16.dp))
                            Text("Scanner", color = ProColors.Text,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    val canClear = !connectionVm.isDemoMode
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .background(
                            if (canClear) Brush.horizontalGradient(
                                listOf(Color(0xFF2A0D0D), Color(0xFF1A0808))
                            ) else Brush.horizontalGradient(listOf(ProColors.Card, ProColors.Card))
                        )
                        .border(1.dp,
                            if (canClear) ProColors.Bad.copy(.4f) else ProColors.Stroke,
                            RoundedCornerShape(12.dp))
                        .clickable(enabled = !loading && canClear) { askClear = true }
                        .padding(vertical = 13.dp), Alignment.Center) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.DeleteSweep, null,
                                tint = if (canClear) ProColors.Bad else ProColors.Sub,
                                modifier = Modifier.size(16.dp))
                            Text("Effacer",
                                color = if (canClear) ProColors.Bad else ProColors.Sub,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }

                // RAW
                if (raw.isNotBlank()) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0F0D09))
                        .border(1.dp, ProColors.Stroke, RoundedCornerShape(12.dp))
                        .padding(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("RAW ELM327", color = ProColors.Sub, fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                            Text(raw, color = ProColors.Primary.copy(.8f), fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        if (askClear) {
            AlertDialog(onDismissRequest = { askClear = false },
                containerColor = Color(0xFF1C1914),
                shape = RoundedCornerShape(18.dp),
                title = {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WarningAmber, null,
                            tint = ProColors.Warn, modifier = Modifier.size(22.dp))
                        Text("Effacer les DTC ?", color = ProColors.Text, fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Text("Cela effacera tous les codes, éteindra le voyant\net réinitialisera les moniteurs.\n\nLes défauts reviennent si la panne persiste.",
                        color = ProColors.Sub, fontSize = 13.sp, lineHeight = 19.sp)
                },
                confirmButton = {
                    Box(Modifier.clip(RoundedCornerShape(10.dp))
                        .background(Brush.horizontalGradient(
                            listOf(Color(0xFF3A1010), Color(0xFF220A0A))
                        ))
                        .border(1.dp, ProColors.Bad.copy(.4f), RoundedCornerShape(10.dp))
                        .clickable {
                            askClear = false
                            scope.launch {
                                loading = true
                                try {
                                    connectionVm.sendSuspend("04")
                                    delay(1_000)
                                    loadDtcs()
                                } catch (e: Exception) {
                                    msg = "Erreur: ${e.message}"
                                } finally { loading = false }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("Confirmer", color = ProColors.Bad,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { askClear = false }) {
                        Text("Annuler", color = ProColors.Sub)
                    }
                }
            )
        }
    }
}

// ── Composables ───────────────────────────────────────────────────────────

@Composable
private fun AiSection(title: String, color: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = color, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(color.copy(.06f))
                .border(1.dp, color.copy(.15f), RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) { content() }
    }
}

@Composable
private fun DtcSection(title: String, color: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = color, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(color.copy(.05f))
                .border(1.dp, color.copy(.15f), RoundedCornerShape(8.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) { content() }
    }
}

@Composable
private fun DtcDashboard(stored: Int, pending: Int, permanent: Int, loading: Boolean) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF221205), Color(0xFF1A0E05))))
        .border(1.dp, ProColors.Primary.copy(.25f), RoundedCornerShape(16.dp))
        .padding(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.HealthAndSafety, null,
                    tint = ProColors.Primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("ÉTAT DU VÉHICULE", color = ProColors.Primary, fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp)
                Spacer(Modifier.weight(1f))
                if (loading) CircularProgressIndicator(Modifier.size(14.dp),
                    color = ProColors.Primary, strokeWidth = 1.5.dp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                DtcCounter("STOCKÉS",    stored,    ProColors.Bad)
                Box(Modifier.width(1.dp).height(48.dp).background(ProColors.Stroke))
                DtcCounter("PENDING",    pending,   ProColors.Warn)
                Box(Modifier.width(1.dp).height(48.dp).background(ProColors.Stroke))
                DtcCounter("PERMANENTS", permanent, ProColors.Sub)
            }
            val total = stored + pending + permanent
            if (total > 0)
                Text("$total code(s) — appuie sur chaque code pour les détails + IA",
                    color = ProColors.Sub, fontSize = 10.sp)
            else if (!loading) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.CheckCircle, null,
                    tint = ProColors.Good, modifier = Modifier.size(14.dp))
                Text("Aucun code défaut détecté", color = ProColors.Good,
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DtcCounter(label: String, count: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$count", color = if (count > 0) color else ProColors.Sub,
            fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace)
        Text(label, color = ProColors.Sub, fontSize = 9.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
    }
}

@Composable
private fun DtcTabRow(tab: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(ProColors.Card)
        .border(1.dp, ProColors.Stroke, RoundedCornerShape(12.dp))
        .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("Stockés" to ProColors.Bad, "Pending" to ProColors.Warn,
            "Permanents" to ProColors.Sub)
            .forEachIndexed { i, (lbl, col) ->
                val sel = tab == i
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (sel) col.copy(.15f) else Color.Transparent)
                    .border(if (sel) 1.dp else 0.dp,
                        if (sel) col.copy(.3f) else Color.Transparent,
                        RoundedCornerShape(10.dp))
                    .clickable { onSelect(i) }.padding(vertical = 8.dp),
                    Alignment.Center) {
                    Text(lbl, color = if (sel) col else ProColors.Sub, fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                }
            }
    }
}

@Composable
private fun DtcCodeCard(code: String, hasAiCache: Boolean, onClick: () -> Unit) {
    val urgency  = DtcDecoder.urgency(code)
    val sevColor = when (urgency) {
        "CRITIQUE" -> ProColors.Bad; "URGENT" -> ProColors.Warn; else -> Color(0xFF38BDF8)
    }

    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .background(ProColors.Card)
        .border(1.dp, ProColors.Stroke, RoundedCornerShape(14.dp))
        .clickable { onClick() }) {
        // Barre latérale
        Box(Modifier.width(4.dp).fillMaxHeight()
            .clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
            .background(Brush.verticalGradient(listOf(sevColor, sevColor.copy(.2f)))))

        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {

            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(code, color = sevColor, fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                Box(Modifier.clip(RoundedCornerShape(5.dp))
                    .background(sevColor.copy(.15f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)) {
                    Text(urgency, color = sevColor, fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                }
                // Badge IA si analyse en cache
                if (hasAiCache) {
                    Box(Modifier.clip(RoundedCornerShape(5.dp))
                        .background(AiColor.copy(.15f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)) {
                        Text("🤖 IA", color = AiColor, fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.ChevronRight, null,
                    tint = ProColors.Sub.copy(.5f), modifier = Modifier.size(18.dp))
            }

            Text(DtcDecoder.describe(code), color = ProColors.Text,
                fontSize = 13.sp, lineHeight = 17.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("🔧 ${DtcDecoder.system(code)}", color = ProColors.Sub, fontSize = 10.sp)
                Text(DtcDecoder.canDrive(code),        color = ProColors.Sub, fontSize = 10.sp)
            }
        }
    }
}

// ── Parser hex robuste ────────────────────────────────────────────────────
private fun parseRobustHex(resp: String): List<Int> {
    val noIdx = resp.uppercase().replace(Regex("\\b\\d+:"), " ")
    val tokens = noIdx.replace(Regex("[^0-9A-F]"), " ").trim()
        .split(Regex("\\s+")).filter { it.isNotBlank() }
    val stream = tokens.joinToString("") { tok ->
        if (tok.length % 2 == 0) tok else "0$tok"
    }
    return stream.chunked(2).mapNotNull { p ->
        if (p.length == 2) p.toIntOrNull(16) else null
    }
}

private fun parseRobustDtc(resp: String, service: Int): List<String> {
    if (resp.isBlank()) return emptyList()
    val up = resp.uppercase()
    if (up.contains("NO DATA") || up.contains("TIMEOUT") ||
        up.contains("UNABLE TO CONNECT") || up.contains("ERR")) return emptyList()
    val bytes = parseRobustHex(resp)
    if (bytes.isEmpty()) return emptyList()
    val svcIdx = bytes.indexOfFirst { it == service }
    if (svcIdx < 0) return emptyList()
    val countRaw = bytes.getOrNull(svcIdx + 1) ?: return emptyList()
    val dtcCount = countRaw.coerceIn(0, 30)
    if (dtcCount == 0) return emptyList()
    val payload = bytes.drop(svcIdx + 2)
    val out = mutableListOf<String>()
    var i = 0
    while (i + 1 < payload.size && out.size < dtcCount) {
        val a = payload[i]; val b = payload[i + 1]; i += 2
        if (a == 0 && b == 0) {
            if (payload.drop(i).all { it == 0 }) break else continue
        }
        val letter = when ((a and 0xC0) shr 6) {
            0 -> 'P'; 1 -> 'C'; 2 -> 'B'; else -> 'U'
        }
        out.add(buildString {
            append(letter); append((a and 0x30) shr 4)
            append((a and 0x0F).toString(16).uppercase())
            append(((b and 0xF0) shr 4).toString(16).uppercase())
            append((b and 0x0F).toString(16).uppercase())
        })
    }
    return out.distinct()
}