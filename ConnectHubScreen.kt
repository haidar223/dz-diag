package com.example.dz_diag

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController

@Composable
fun ConnectHubScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    val (statusText, statusColor) = when {
        connectionVm.isWifiConnected -> "Wi-Fi connecté" to ProColors.Good
        connectionVm.isBtConnected -> "Bluetooth/BLE connecté" to ProColors.Good
        connectionVm.isDemoMode -> "Mode démo" to ProColors.Warn
        else -> "Non connecté" to ProColors.Bad
    }

    ProBackground {
        Column(Modifier.fillMaxSize()) {

            ProHeader(
                title = "Connexion",
                statusText = statusText,
                statusColor = statusColor,
                rightAction = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Retour",
                            tint = ProColors.Sub
                        )
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

                Text(
                    "Choisir un mode de connexion",
                    color = ProColors.Text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    "Wi-Fi, Bluetooth Classic ou BLE/UART",
                    color = ProColors.Sub,
                    fontSize = 12.sp
                )

                ConnexionBouton(
                    titre = "Connexion Wi-Fi",
                    detail = "IP: 192.168.0.10  —  Port: 35000",
                    icone = Icons.Outlined.Wifi,
                    couleur = Color(0xFF2D6BFF),
                    actif = connectionVm.isWifiConnected,
                    onClick = { navController.navigate(Routes.WIFI) }
                )

                ConnexionBouton(
                    titre = "Connexion Bluetooth",
                    detail = "ELM327 Classic / SPP appairé",
                    icone = Icons.Outlined.Bluetooth,
                    couleur = Color(0xFF00C2FF),
                    actif = connectionVm.isBtConnected,
                    onClick = { navController.navigate(Routes.BT) }
                )

                ConnexionBouton(
                    titre = "Connexion BLE",
                    detail = "Module BLE type NUS / HM-10 / UART",
                    icone = Icons.Outlined.Bluetooth,
                    couleur = Color(0xFF17C964),
                    actif = connectionVm.isBtConnected,
                    onClick = { navController.navigate(Routes.BLE) }
                )

                ConnexionBouton(
                    titre = "Mode Démo",
                    detail = "Tester sans dongle — données simulées",
                    icone = Icons.Outlined.PhoneAndroid,
                    couleur = Color(0xFFF59E0B),
                    actif = connectionVm.isDemoMode &&
                            !connectionVm.isWifiConnected &&
                            !connectionVm.isBtConnected,
                    onClick = { connectionVm.connectWifiDemo() }
                )

                connectionVm.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                    Text("⚠️ $err", color = ProColors.Bad, fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = { connectionVm.disconnect("Déconnecté.") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !connectionVm.isConnecting
                ) {
                    Text("Déconnecter", color = ProColors.Sub)
                }
            }
        }
    }
}

@Composable
private fun ConnexionBouton(
    titre: String,
    detail: String,
    icone: ImageVector,
    couleur: Color,
    actif: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (actif) couleur.copy(0.1f) else ProColors.Card)
            .border(
                if (actif) 2.dp else 1.dp,
                if (actif) couleur.copy(0.6f) else ProColors.Stroke,
                shape
            )
            .clickable { onClick() }
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(couleur.copy(0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icone, null, tint = couleur, modifier = Modifier.size(26.dp))
        }

        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    titre,
                    color = ProColors.Text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )

                if (actif) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(couleur.copy(0.2f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "ACTIF",
                            color = couleur,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(3.dp))
            Text(detail, color = ProColors.Sub, fontSize = 12.sp)
        }
    }
}