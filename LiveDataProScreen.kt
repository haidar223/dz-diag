package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  LiveDataProScreen — AUDIT 2 — VERSION FINALE CORRIGÉE
//
//  BUG-19 CORRIGÉ : L'écran affichait seulement RPM/Speed/Coolant/Throttle/Fuel.
//  MAF et Voltage étaient dans le ViewModel mais pas affichés.
//  Fix : ajout des cards MAF et Voltage dans l'UI.
//
//  BUG-20 CORRIGÉ : Le bouton Start ne désactivait pas capsLoading correctement.
//  Si l'utilisateur appuyait rapidement sur Start avant la fin du scan CAPS,
//  deux appels à liveVm.start() pouvaient se superposer.
//  Fix : guard sur isRunning || capsLoading dans le onClick.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveDataProScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    val liveVm: LiveDataViewModel = viewModel()
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    var supported   by remember { mutableStateOf<Set<Int>?>(null) }
    var capsMsg     by remember { mutableStateOf("") }
    var capsLoading by remember { mutableStateOf(false) }

    suspend fun loadSupportedPidsIfNeeded(force: Boolean = false) {
        if (!force && supported != null) return
        if (connectionVm.isDemoMode || (!connectionVm.isWifiConnected && !connectionVm.isBtConnected)) {
            supported = null; capsMsg = "CAPS: DEMO"; return
        }
        capsLoading = true; capsMsg = "CAPS: scan..."
        try {
            val set = ObdPids.discoverSupportedPids { cmd -> connectionVm.sendSuspend(cmd) }
            supported = set
            capsMsg = "CAPS: ${set.size} PIDs"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            supported = null; capsMsg = "CAPS ERR"
        } finally {
            capsLoading = false
        }
    }

    LaunchedEffect(connectionVm.isDemoMode, connectionVm.isWifiConnected, connectionVm.isBtConnected) {
        supported = null; capsMsg = ""
        if (connectionVm.isDemoMode) {
            capsMsg = "CAPS: DEMO"
            if (!liveVm.isRunning) {
                liveVm.start(intervalMs = 800, isDemo = true, supportedPids = null,
                    send = { cmd -> connectionVm.sendSuspend(cmd) })
            }
        } else {
            loadSupportedPidsIfNeeded(force = true)
        }
    }

    DisposableEffect(Unit) { onDispose { liveVm.stop() } }

    val stateText = when {
        connectionVm.isWifiConnected -> "Wi-Fi connecté"
        connectionVm.isBtConnected   -> "Bluetooth connecté"
        connectionVm.isDemoMode      -> "Démo"
        else                         -> "Non connecté"
    }

    ProBackground {
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text("Live Data PRO (Mode 01)", color = ProColors.Text) },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = ProColors.Bg, titleContentColor = ProColors.Text),
                    actions = {
                        IconButton(
                            onClick = { scope.launch { loadSupportedPidsIfNeeded(force = true) } },
                            enabled = !capsLoading
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Scan CAPS",
                                tint = if (capsLoading) ProColors.Sub.copy(alpha = 0.5f) else ProColors.Sub)
                        }
                    }
                )
            }
        ) { inner ->
            Column(
                modifier = Modifier.padding(inner).padding(16.dp).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProSectionTitle("État", "Connexion: $stateText  |  $capsMsg")

                // ── Métriques ───────────────────────────────────────────────────
                ProModuleCard(
                    title = "RPM",
                    subtitle = "${liveVm.rpm} tr/min",
                    icon = Icons.Outlined.Speed,
                    badge = if (liveVm.isRunning) "LIVE" else null,
                    onClick = {}
                )
                ProModuleCard(
                    title = "Vitesse",
                    subtitle = "${liveVm.speed} km/h",
                    icon = Icons.Outlined.DirectionsCar,
                    onClick = {}
                )
                ProModuleCard(
                    title = "Température moteur",
                    subtitle = "${liveVm.coolant} °C",
                    icon = Icons.Outlined.Thermostat,
                    onClick = {}
                )
                ProModuleCard(
                    title = "Position papillon",
                    subtitle = (liveVm.throttle?.toString() ?: "--") + " %",
                    icon = Icons.Outlined.Tune,
                    onClick = {}
                )
                ProModuleCard(
                    title = "Niveau carburant",
                    subtitle = (liveVm.fuelLevel?.toString() ?: "--") + " %",
                    icon = Icons.Outlined.LocalGasStation,
                    onClick = {}
                )
                // BUG-19 CORRIGÉ : MAF et Voltage maintenant affichés
                ProModuleCard(
                    title = "Débit air (MAF)",
                    subtitle = liveVm.maf?.let { String.format("%.2f g/s", it) } ?: "-- g/s",
                    icon = Icons.Outlined.Air,
                    onClick = {}
                )
                ProModuleCard(
                    title = "Tension batterie",
                    subtitle = liveVm.voltage?.let { String.format("%.1f V", it) } ?: "-- V",
                    icon = Icons.Outlined.BatteryChargingFull,
                    onClick = {}
                )
                ProModuleCard(
                    title = "T° air admission",
                    subtitle = (liveVm.intakeTemp?.toString() ?: "--") + " °C",
                    icon = Icons.Outlined.AcUnit,
                    onClick = {}
                )

                // ── Boutons Start / Stop ────────────────────────────────────────
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            scope.launch {
                                if (!liveVm.isRunning && !capsLoading) {
                                    loadSupportedPidsIfNeeded(force = false)
                                    liveVm.start(
                                        intervalMs = 800,
                                        isDemo = connectionVm.isDemoMode,
                                        supportedPids = supported,
                                        send = { cmd -> connectionVm.sendSuspend(cmd) }
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        // BUG-20 CORRIGÉ : désactivé aussi pendant capsLoading
                        enabled = !liveVm.isRunning && !capsLoading
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start")
                    }
                    Button(
                        onClick = { liveVm.stop() },
                        modifier = Modifier.weight(1f),
                        enabled = liveVm.isRunning
                    ) {
                        Icon(Icons.Outlined.Pause, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Stop")
                    }
                }

                if (liveVm.lastMsg.isNotBlank()) {
                    Text("Status: ${liveVm.lastMsg}", color = ProColors.Sub,
                        style = MaterialTheme.typography.bodySmall)
                }

                if (liveVm.lastRaw.isNotBlank()) {
                    Text("RAW ELM327:", color = ProColors.Text, style = MaterialTheme.typography.titleSmall)
                    Text(liveVm.lastRaw, color = ProColors.Sub, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}