package com.example.dz_diag

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PidCapabilitiesScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    val scope = rememberCoroutineScope()
    var pidList by remember { mutableStateOf<List<Int>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val (statusText, statusColor) = when {
        connectionVm.isWifiConnected -> "Wi-Fi connecté"     to ProColors.Good
        connectionVm.isBtConnected   -> "Bluetooth connecté" to ProColors.Good
        connectionVm.isDemoMode      -> "Mode démo"          to ProColors.Warn
        else                         -> "Non connecté"       to ProColors.Bad
    }

    // CORRIGÉ : 80+ descriptions au lieu de 10
    val pidLabels = remember { mapOf(
        0x01 to "Statut moniteurs / MIL (DTC count)",
        0x02 to "DTC ayant causé le Freeze Frame",
        0x03 to "Statut système carburant (B1/B2)",
        0x04 to "Charge moteur calculée (%)",
        0x05 to "Température liquide refroidissement (°C)",
        0x06 to "Correction court terme carburant B1 (%)",
        0x07 to "Correction long terme carburant B1 (%)",
        0x08 to "Correction court terme carburant B2 (%)",
        0x09 to "Correction long terme carburant B2 (%)",
        0x0A to "Pression carburant (kPa)",
        0x0B to "Pression absolue collecteur MAP (kPa)",
        0x0C to "Régime moteur (tr/min)",
        0x0D to "Vitesse véhicule (km/h)",
        0x0E to "Avance allumage cylindre 1 (°)",
        0x0F to "Température air admission IAT (°C)",
        0x10 to "Débit massique air MAF (g/s)",
        0x11 to "Position papillon TPS (%)",
        0x12 to "Statut air secondaire",
        0x13 to "Sondes O2 présentes (Bank 1/2)",
        0x14 to "Sonde O2 B1S1 — tension (mV) + STFT (%)",
        0x15 to "Sonde O2 B1S2 — tension (mV) + STFT (%)",
        0x16 to "Sonde O2 B1S3 — tension (mV)",
        0x17 to "Sonde O2 B1S4 — tension (mV)",
        0x18 to "Sonde O2 B2S1 — tension (mV)",
        0x19 to "Sonde O2 B2S2 — tension (mV)",
        0x1A to "Sonde O2 B2S3 — tension (mV)",
        0x1B to "Sonde O2 B2S4 — tension (mV)",
        0x1C to "Norme OBD du véhicule",
        0x1D to "Sondes O2 présentes (bits)",
        0x1E to "Statut entrée auxiliaire",
        0x1F to "Durée depuis démarrage moteur (s)",
        0x20 to "PIDs supportés — groupe [21 – 40]",
        0x21 to "Distance parcouru avec MIL allumé (km)",
        0x22 to "Pression relative rail carburant (kPa)",
        0x23 to "Pression directe rail carburant (kPa)",
        0x24 to "O2 B1S1 — ratio air/carburant + tension",
        0x25 to "O2 B1S2 — ratio air/carburant + tension",
        0x26 to "O2 B1S3 — ratio air/carburant + tension",
        0x27 to "O2 B1S4 — ratio air/carburant + tension",
        0x28 to "O2 B2S1 — ratio air/carburant + tension",
        0x29 to "O2 B2S2 — ratio air/carburant + tension",
        0x2A to "O2 B2S3 — ratio air/carburant + tension",
        0x2B to "O2 B2S4 — ratio air/carburant + tension",
        0x2C to "EGR commandé (%)",
        0x2D to "Erreur EGR (%)",
        0x2E to "Purge évaporative commandée (%)",
        0x2F to "Niveau carburant (%)",
        0x30 to "Nombre de cycles depuis reset moniteurs",
        0x31 to "Distance depuis reset DTC (km)",
        0x32 to "Pression vapeur évaporative (Pa)",
        0x33 to "Pression atmosphérique barométrique (kPa)",
        0x34 to "O2 B1S1 — ratio equiv. + courant (mA)",
        0x35 to "O2 B1S2 — ratio equiv. + courant (mA)",
        0x36 to "O2 B1S3 — ratio equiv. + courant (mA)",
        0x37 to "O2 B1S4 — ratio equiv. + courant (mA)",
        0x38 to "O2 B2S1 — ratio equiv. + courant (mA)",
        0x39 to "O2 B2S2 — ratio equiv. + courant (mA)",
        0x3A to "O2 B2S3 — ratio equiv. + courant (mA)",
        0x3B to "O2 B2S4 — ratio equiv. + courant (mA)",
        0x3C to "Température catalyseur B1 Amont (°C)",
        0x3D to "Température catalyseur B2 Amont (°C)",
        0x3E to "Température catalyseur B1 Aval (°C)",
        0x3F to "Température catalyseur B2 Aval (°C)",
        0x40 to "PIDs supportés — groupe [41 – 60]",
        0x41 to "Statut moniteurs — cycle de conduite actuel",
        0x42 to "Tension batterie / module contrôle (V)",
        0x43 to "Charge moteur absolue (%)",
        0x44 to "Ratio air/carburant commandé",
        0x45 to "Position papillon relative (%)",
        0x46 to "Température air ambiant extérieur (°C)",
        0x47 to "Position papillon absolue B (%)",
        0x48 to "Position papillon absolue C (%)",
        0x49 to "Position accélérateur D (%)",
        0x4A to "Position accélérateur E (%)",
        0x4B to "Position accélérateur F (%)",
        0x4C to "Position papillon commandée — actuateur (%)",
        0x4D to "Durée avec MIL allumé (min)",
        0x4E to "Durée depuis dernier reset DTC (min)",
        0x4F to "Plage max ratio O2 / tension / courant",
        0x50 to "Plage max débit MAF (g/s)",
        0x51 to "Type de carburant utilisé",
        0x52 to "Taux éthanol dans le carburant (%)",
        0x53 to "Pression absolue vapeur évap. (kPa)",
        0x54 to "Pression relative vapeur évap. (Pa)",
        0x55 to "Correction CT — plage large B1 (%)",
        0x56 to "Correction LT — plage large B1 (%)",
        0x57 to "Correction CT — plage large B2 (%)",
        0x58 to "Correction LT — plage large B2 (%)",
        0x59 to "Pression absolue rail carburant (kPa)",
        0x5A to "Position relative pédale accélérateur (%)",
        0x5B to "Charge batterie hybride (%)",
        0x5C to "Température huile moteur (°C)",
        0x5D to "Timing injection carburant (°)",
        0x5E to "Consommation carburant moteur (L/h)",
        0x5F to "Exigences norme émissions",
        0x60 to "PIDs supportés — groupe [61 – 80]",
        0x61 to "Couple relatif demandé — conducteur (%)",
        0x62 to "Couple moteur effectif (%)",
        0x63 to "Couple de référence moteur (Nm)",
        0x65 to "Statut air auxiliaire entrant"
    )}

    fun pidIcon(pid: Int): ImageVector = when (pid) {
        0x0C           -> Icons.Outlined.Speed
        0x0D           -> Icons.Outlined.DirectionsCar
        0x05, 0x0F,
        0x3C, 0x3D,
        0x3E, 0x3F,
        0x5C           -> Icons.Outlined.Thermostat
        0x04, 0x43     -> Icons.Outlined.TrendingUp
        0x0B, 0x0A,
        0x22, 0x23     -> Icons.Outlined.Compress
        0x10           -> Icons.Outlined.Air
        0x11, 0x45,
        0x47, 0x48     -> Icons.Outlined.TireRepair
        0x2F, 0x51     -> Icons.Outlined.LocalGasStation
        0x42           -> Icons.Outlined.BatteryChargingFull
        0x46           -> Icons.Outlined.WbSunny
        0x14, 0x15,
        0x24, 0x25     -> Icons.Outlined.Science
        0x01, 0x41     -> Icons.Outlined.FactCheck
        0x20, 0x40,
        0x60           -> Icons.AutoMirrored.Outlined.List
        0x06, 0x07,
        0x08, 0x09     -> Icons.Outlined.Tune
        else           -> Icons.Outlined.Circle
    }

    suspend fun scanSupportedPids() {
        loading = true; message = null
        try {
            val set = ObdPids.discoverSupportedPids { cmd -> connectionVm.sendSuspend(cmd) }
            pidList = set.toList().sorted()
            message = when {
                connectionVm.isDemoMode -> "Mode démo — données simulées."
                pidList.isEmpty()       -> "Aucun PID détecté. Véhicule connecté ?"
                else                    -> "Scan terminé. ${pidList.size} PID(s) supportés."
            }
        } catch (e: Exception) {
            message = "Erreur: ${e.message}"
        } finally { loading = false }
    }

    ProBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text("Capacités PIDs", color = ProColors.Text) },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = ProColors.Sub)
                        }
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { scanSupportedPids() } }, enabled = !loading) {
                            Icon(Icons.Outlined.Refresh, null, tint = ProColors.Sub)
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = ProColors.Bg, titleContentColor = ProColors.Text
                    )
                )
            }
        ) { inner ->
            Column(
                modifier = Modifier.padding(inner).fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProHeader(title = "Mode 01 • Supported PIDs", statusText = statusText, statusColor = statusColor)
                ProSectionTitle(title = "Résultat", subtitle = "${pidList.size} PID(s) détecté(s)")

                message?.let { Text(it, color = ProColors.Sub, style = MaterialTheme.typography.bodySmall) }

                Button(onClick = { scope.launch { scanSupportedPids() } }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loading) "Scan en cours…" else "Scanner les PIDs")
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 18.dp)
                ) {
                    if (pidList.isEmpty() && !loading) {
                        item { Text("Appuie sur « Scanner les PIDs ».", color = ProColors.Sub, style = MaterialTheme.typography.bodySmall) }
                    }
                    items(pidList) { pid ->
                        val hexStr  = pid.toString(16).padStart(2, '0').uppercase()
                        val label   = pidLabels[pid] ?: "PID réservé / constructeur"
                        val isGroup = pid == 0x20 || pid == 0x40 || pid == 0x60
                        ProModuleCard(
                            title    = "PID 0x$hexStr ($pid)",
                            subtitle = label,
                            icon     = pidIcon(pid),
                            badge    = if (isGroup) "GROUPE" else null,
                            accent   = if (isGroup) ProColors.Warn else ProColors.Primary,
                            onClick  = {}
                        )
                    }
                }
            }
        }
    }
}