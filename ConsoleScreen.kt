package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  ConsoleScreen — AUDIT 4 — VERSION FINALE
//
//  BUG-C1 : La console ne scrollait pas automatiquement vers le bas après
//           chaque nouvelle réponse → l'utilisateur devait scroller
//           manuellement pour voir la dernière réponse.
//           Fix : LaunchedEffect sur console qui appelle scrollState.animateScrollTo(max).
//
//  BUG-C2 : interpret() cherchait "43" dans resp pour Mode 03, mais si la
//           réponse contient "SEARCHING..." ou un header CAN comme "7E8 06 43",
//           le check resp.contains("43") pouvait retourner true même sur
//           une réponse vide. Fix : check plus strict.
//
//  BUG-C3 : Pas de commandes prédéfinies utiles → l'utilisateur devait
//           tout taper manuellement. Fix : ajout de boutons de raccourcis
//           pour les commandes les plus courantes.
//
//  BUG-C4 : La console affichait les données brutes sans interprétation
//           des valeurs numériques. Fix : interpret() amélioré pour parser
//           et afficher les valeurs décodées (RPM, Speed, Temp...).
//
//  BUG-C5 : Pas de bouton "Effacer" pour vider la console.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollState as rememberHScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsoleScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    var command by remember { mutableStateOf("0902") }
    var console by remember { mutableStateOf("Console ELM327 — DZ-DIAG PRO\nTape une commande ou utilise les raccourcis ci-dessous.\n") }

    val scope       = rememberCoroutineScope()
    var sending     by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val hScroll     = rememberHScrollState()

    // BUG-C1 CORRIGÉ : auto-scroll vers le bas
    LaunchedEffect(console) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    // BUG-C4 CORRIGÉ : interprétation enrichie avec décodage des valeurs
    fun interpret(cmd: String, resp: String): String {
        val c   = cmd.trim().uppercase()
        val up  = resp.uppercase()

        // Erreurs communes
        if (up.contains("NO DATA"))           return "⚠️  NO DATA — PID non supporté ou ECU hors tension"
        if (up.contains("UNABLE TO CONNECT")) return "❌  UNABLE TO CONNECT — protocole incompatible"
        if (up.contains("TIMEOUT"))           return "⏱️  TIMEOUT — ECU ne répond pas"
        if (up.contains("ERR"))               return "❌  ERREUR ELM327"
        if (up.contains("SEARCHING"))         return "🔍  SEARCHING — recherche protocole en cours"

        return when {
            // Mode AT
            c.startsWith("AT") -> {
                if (up.contains("OK") || up.contains("ELM327")) "✅  Commande AT acceptée"
                else "ℹ️  Réponse AT: $resp"
            }

            // Mode 01 — Décodage des valeurs courantes
            c == "010C" -> {
                val rpm = ObdPids.parseRpm(resp)
                if (rpm != null) "✅  RPM = $rpm tr/min" else "⚠️  Mode 01 PID 0C — parse échoué"
            }
            c == "010D" -> {
                val spd = ObdPids.parseSpeed(resp)
                if (spd != null) "✅  Vitesse = $spd km/h" else "⚠️  Mode 01 PID 0D — parse échoué"
            }
            c == "0105" -> {
                val tmp = ObdPids.parseCoolant(resp)
                if (tmp != null) "✅  T° liquide = $tmp °C" else "⚠️  Mode 01 PID 05 — parse échoué"
            }
            c == "0101" -> {
                val milOk = up.contains("41") && up.contains("01")
                if (milOk) "✅  Moniteurs PID 01 reçu — voir écran Moniteurs pour décodage"
                else "⚠️  Mode 01 PID 01 — réponse inattendue"
            }
            c.startsWith("01") -> {
                if (up.contains("41")) "✅  Mode 01 réponse OK"
                else "⚠️  Mode 01 — NO DATA ou parse échoué"
            }

            // Mode 02 — Freeze Frame
            c.startsWith("02") -> {
                if (up.contains("42")) "✅  Mode 02 (Freeze Frame) réponse OK"
                else "⚠️  Mode 02 — Aucun Freeze Frame ou PID non supporté"
            }

            // Mode 03 — DTC BUG-C2 CORRIGÉ : check strict
            c == "03" -> {
                val bytes = resp.uppercase().replace(Regex("[^0-9A-F ]"), "").trim()
                    .split(Regex("\\s+")).mapNotNull { it.toIntOrNull(16) }
                val svcIdx = bytes.indexOfFirst { it == 0x43 }
                if (svcIdx >= 0) {
                    val count = bytes.getOrNull(svcIdx + 1) ?: 0
                    if (count == 0) "✅  Mode 03 — Aucun DTC stocké"
                    else "✅  Mode 03 — $count DTC(s) détecté(s) → voir écran DTC"
                } else "⚠️  Mode 03 — Réponse invalide"
            }

            c == "04" -> {
                if (up.contains("44") || up.contains("OK")) "✅  Mode 04 — DTC effacés avec succès"
                else "⚠️  Mode 04 — Effacement refusé"
            }

            c == "07" -> {
                if (up.contains("47")) "✅  Mode 07 — DTC pending lus"
                else "⚠️  Mode 07 — Aucun DTC pending"
            }

            c == "0A" -> {
                if (up.contains("4A")) "✅  Mode 0A — DTC permanents lus"
                else "⚠️  Mode 0A — Aucun DTC permanent"
            }

            // Mode 06
            c.startsWith("06") -> {
                if (up.contains("46")) "✅  Mode 06 — Test On-Board reçu"
                else "⚠️  Mode 06 — Non supporté sur ce protocole"
            }

            // Mode 09
            c == "0902" -> {
                val vinParsed = ObdParser.parseVin(resp)
                if (vinParsed != null) "✅  VIN = $vinParsed"
                else "⚠️  Mode 09 PID 02 — VIN non parsé"
            }
            c.startsWith("09") -> {
                if (up.contains("49")) "✅  Mode 09 — Info véhicule reçue"
                else "⚠️  Mode 09 — Non supporté"
            }

            else -> {
                if (up.contains("OK")) "✅  Commande acceptée"
                else "ℹ️  Réponse reçue"
            }
        }
    }

    // BUG-C3 : raccourcis commandes utiles
    val shortcuts = listOf(
        "ATZ" to "Reset",      "ATDP" to "Protocole", "0100" to "PIDs sup.",
        "0101" to "Moniteurs", "010C" to "RPM",        "010D" to "Vitesse",
        "0105" to "T° eau",    "0142" to "Tension",    "03" to "DTC",
        "07" to "Pending",     "0902" to "VIN",        "0600" to "Mode06"
    )

    val statusText = when {
        connectionVm.isWifiConnected -> "Wi-Fi"
        connectionVm.isBtConnected   -> "Bluetooth"
        connectionVm.isDemoMode      -> "Démo"
        else                         -> "Non connecté"
    }
    val statusColor = when {
        connectionVm.isWifiConnected || connectionVm.isBtConnected -> ProColors.Good
        connectionVm.isDemoMode -> ProColors.Warn
        else -> ProColors.Bad
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("CONSOLE OBD", fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            color = ProColors.Text, letterSpacing = 1.sp)
                        Text("Commandes ELM327 / OBD-II", fontSize = 10.sp, color = ProColors.Sub)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back",
                            tint = ProColors.Sub)
                    }
                },
                actions = {
                    // BUG-C5 CORRIGÉ : bouton effacer
                    IconButton(onClick = {
                        console = "Console effacée.\n"
                    }) {
                        Icon(Icons.Outlined.DeleteSweep, null, tint = ProColors.Sub)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = ProColors.Bg)
            )
        },
        containerColor = Color.Transparent
    ) { inner ->
        ProBackground {
            Column(
                modifier = Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Bandeau connexion
                Row(
                    Modifier.fillMaxWidth()
                        .background(statusColor.copy(.1f), RoundedCornerShape(8.dp))
                        .border(1.dp, statusColor.copy(.3f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(statusColor))
                    Text(statusText, color = statusColor, fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                }

                // Raccourcis — BUG-C3
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(hScroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    shortcuts.forEach { (cmd, label) ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ProColors.Card)
                                .border(1.dp, ProColors.Stroke, RoundedCornerShape(8.dp))
                                .clickable { command = cmd }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(cmd, color = ProColors.Primary, fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                Text(label, color = ProColors.Sub, fontSize = 8.sp)
                            }
                        }
                    }
                }

                // Fenêtre console
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF050805))
                        .border(1.dp, ProColors.Stroke, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                        .verticalScroll(scrollState)
                ) {
                    Text(
                        text = console,
                        color = Color(0xFF33FF66),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 18.sp
                    )
                }

                // Champ de saisie
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it.uppercase().trim() },
                    label = { Text("Commande ELM327 / OBD",
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        color = ProColors.Text
                    )
                )

                // Bouton Envoyer
                Button(
                    onClick = {
                        val cmd = command.trim()
                        if (cmd.isBlank()) return@Button
                        scope.launch {
                            sending = true
                            val resp = connectionVm.sendSuspend(cmd)
                            val info = interpret(cmd, resp)
                            console += "\n━━━━━━━━━━━━━━━━━━━━\n> $cmd\n$info\n$resp\n"
                            sending = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !sending && !connectionVm.isConnecting,
                    colors = ButtonDefaults.buttonColors(containerColor = ProColors.Primary)
                ) {
                    if (sending) {
                        CircularProgressIndicator(Modifier.size(16.dp),
                            color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Send, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (sending) "Envoi en cours..." else "Envoyer",
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}