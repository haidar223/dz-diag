package com.example.dz_diag

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController

data class ProItem(
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val route: String,
    val badge: String? = null,
    val accent: Color = ProColors.Primary
)

@Composable
fun DashboardScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel,
    modifier: Modifier = Modifier
) {
    val isConnected = connectionVm.isWifiConnected || connectionVm.isBtConnected

    val (statusText, statusColor) = when {
        connectionVm.isWifiConnected -> "Wi-Fi connecté"     to ProColors.Good
        connectionVm.isBtConnected   -> "Bluetooth connecté" to ProColors.Good
        connectionVm.isDemoMode      -> "Mode démo"          to ProColors.Warn
        else                         -> "Non connecté"       to ProColors.Bad
    }

    val connectBadge  = if (isConnected) "CONNECTED" else if (connectionVm.isDemoMode) "DEMO" else "PRO"
    val connectAccent = if (isConnected) ProColors.Good else if (connectionVm.isDemoMode) ProColors.Warn else ProColors.Accent

    // BUG 4 CORRIGÉ : Moniteurs prêts → Routes.READINESS, Tests Mode 06 → Routes.MODE06
    // BUG 8 CORRIGÉ : ECU Info visible dans la liste principale (plus seulement dans outils)
    val modules = listOf(
        ProItem("Connexion",        "Wi-Fi / Bluetooth ELM327",          Icons.Outlined.SettingsInputAntenna, Routes.CONNECT,    badge = connectBadge, accent = connectAccent),
        ProItem("Codes DTC",        "Lire / effacer — Mode 03/07/0A",    Icons.Outlined.MedicalServices,      Routes.DTC),
        ProItem("Moniteurs prêts",  "État CT/IVL — Mode 01 PID 01",      Icons.AutoMirrored.Outlined.FactCheck,            Routes.READINESS,  badge = "CT"),
        ProItem("Tests Mode 06",    "On-Board Monitoring Tests",          Icons.Outlined.Science,              Routes.MODE06,     badge = "NEW"),
        ProItem("Live Data PRO",    "Mesures temps réel — Mode 01",       Icons.Outlined.Speed,                Routes.LIVE_PRO,   badge = "LIVE"),
        ProItem("Freeze Frame",     "Données figées — Mode 02",           Icons.Outlined.Timeline,             Routes.FREEZE),
        ProItem("Capacités PIDs",   "PIDs supportés 0100/0120/0140…",     Icons.AutoMirrored.Outlined.List,    Routes.CAPS),
        ProItem("Décodeur VIN",     "Numéro châssis — Mode 09 PID 02",    Icons.Outlined.QrCode,               Routes.VIN),
        ProItem("Infos ECU",        "ECU Name, CalID, CVN — Mode 09",     Icons.Outlined.Memory,               Routes.ECU),
        ProItem("Console OBD",      "Commandes AT/OBD manuelles",         Icons.Outlined.Terminal,             Routes.CONSOLE),
        ProItem("Rapport",          "Export / résumé diagnostic",         Icons.Outlined.Description,          Routes.REPORT),
        ProItem("À propos",         "Version — PFE DZ-DIAG PRO",         Icons.Outlined.Info,                 Routes.ABOUT)
    )

    ProBackground(modifier) {
        Column(Modifier.fillMaxSize()) {

            ProHeader(
                title       = "DZ-DIAG PRO",
                statusText  = statusText,
                statusColor = statusColor,
                rightAction = {
                    IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Réglages", tint = ProColors.Sub)
                    }
                }
            )

            ProQuickActionsRow(
                actions = listOf(
                    Triple("Connect",   Icons.Outlined.SettingsInputAntenna, { navController.navigate(Routes.CONNECT) }),
                    Triple("DTC",       Icons.Outlined.MedicalServices,      { navController.navigate(Routes.DTC) }),
                    Triple("Live",      Icons.Outlined.Speed,                { navController.navigate(Routes.LIVE_PRO) }),
                    Triple("Moniteurs", Icons.AutoMirrored.Outlined.FactCheck,            { navController.navigate(Routes.READINESS) })
                ),
                modifier = Modifier.padding(bottom = 8.dp)
            )

            LazyColumn(
                contentPadding    = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier          = Modifier.fillMaxSize()
            ) {
                item {
                    ProSectionTitle(
                        title    = "Diagnostic complet OBD-II",
                        subtitle = "Tous les modes — ELM327 Wi-Fi / Bluetooth"
                    )
                }
                items(modules) { item ->
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        ProModuleCard(
                            title   = item.title,
                            subtitle = item.subtitle,
                            icon    = item.icon,
                            badge   = item.badge,
                            accent  = item.accent,
                            onClick = { navController.navigate(item.route) }
                        )
                    }
                }
            }
        }
    }
}