package com.example.dz_diag


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasuresScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel,
    liveVm: LiveDataViewModel
) {
    val bg = Brush.verticalGradient(
        colors = listOf(Color(0xFF06124A), Color(0xFF070B2B))
    )

    // Demo simulation values (only used when demo)
    var simRpm by remember { mutableStateOf(900) }
    var simSpeed by remember { mutableStateOf(0) }
    var simTemp by remember { mutableStateOf(78) }

    LaunchedEffect(connectionVm.isDemoMode) {
        while (connectionVm.isDemoMode) {
            simRpm = (750..3200).random()
            simSpeed = (0..160).random()
            simTemp = (70..105).random()
            delay(800)
        }
    }

    val rpm = if (connectionVm.isDemoMode) simRpm else liveVm.rpm
    val speed = if (connectionVm.isDemoMode) simSpeed else liveVm.speed
    val temp = if (connectionVm.isDemoMode) simTemp else liveVm.coolant

    val status = when {
        connectionVm.isWifiConnected -> "🟢 Connecté Wi-Fi"
        connectionVm.isBtConnected -> "🔵 Connecté Bluetooth"
        connectionVm.isDemoMode -> "🟡 Mode Démo"
        else -> "🔴 Non connecté"
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Mesures", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color(0xFFE9E9E9),
                    titleContentColor = Color.Black,
                    navigationIconContentColor = Color.Black
                )
            )
        },
        containerColor = Color.Transparent
    ) { inner ->
        Column(
            modifier = Modifier
                .padding(inner)
                .background(bg)
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E2C5A))
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("État", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(status, color = Color.White.copy(alpha = 0.9f))
                    if (!connectionVm.isDemoMode) {
                        Spacer(Modifier.height(6.dp))
                        Text("Lecture PID: 010C / 010D / 0105", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // ---- Gauges (simple + clean) ----
            GaugeCard(
                title = "RPM",
                valueText = "$rpm tr/min",
                progress = (rpm / 6000f).coerceIn(0f, 1f),
                rightIcon = Icons.Outlined.Tune
            )

            GaugeCard(
                title = "Vitesse",
                valueText = "$speed km/h",
                progress = (speed / 220f).coerceIn(0f, 1f),
                rightIcon = Icons.Outlined.Speed
            )

            GaugeCard(
                title = "Température moteur",
                valueText = "$temp °C",
                progress = ((temp - 40) / 80f).coerceIn(0f, 1f),
                rightIcon = Icons.Outlined.Thermostat
            )

            Spacer(Modifier.height(6.dp))

            // ---- Actions ----
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { navController.navigate(Routes.DASHBOARD) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Dashboard") }

                Button(
                    onClick = {
                        // Si tu veux forcer le retour demo
                        connectionVm.disconnect()

                        liveVm.stop()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC96A1B))
                ) { Text("Mode Démo") }
            }
        }
    }
}

@Composable
private fun GaugeCard(
    title: String,
    valueText: String,
    progress: Float,
    rightIcon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E3A66))
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(valueText, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                Icon(rightIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                trackColor = Color.White.copy(alpha = 0.18f)
            )
        }
    }
}
