package com.example.dz_diag

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiConnectScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    var host by remember { mutableStateOf("192.168.0.10") }
    var port by remember { mutableStateOf("35000") }

    val error      = connectionVm.lastError
    val connecting = connectionVm.isConnecting

    val stateText = when {
        connectionVm.isWifiConnected -> "✅ Wi-Fi connecté (réel)"
        connectionVm.isBtConnected   -> "✅ Bluetooth connecté (réel)"
        connectionVm.isDemoMode      -> "🟡 Mode démo"
        else                         -> "🔴 Non connecté"
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Connexion Wi-Fi ELM327") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Retour")
                    }
                }
            )
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .padding(inner)
                .padding(16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            Text("État: $stateText")

            OutlinedTextField(
                value         = host,
                onValueChange = { host = it },
                label         = { Text("IP du dongle") },
                modifier      = Modifier.fillMaxWidth(),
                singleLine    = true,
                placeholder   = { Text("192.168.0.10  /  192.168.4.1") }
            )

            OutlinedTextField(
                value         = port,
                onValueChange = { port = it.filter { c -> c.isDigit() } },
                label         = { Text("Port") },
                modifier      = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine    = true,
                placeholder   = { Text("35000") }
            )

            Button(
                onClick = {
                    val h = host.trim()
                    val p = port.toIntOrNull() ?: 35000
                    if (h.isBlank()) {
                        connectionVm.resetToDemo("IP vide.")
                        return@Button
                    }
                    // FIX : reconnectWifi n'existe pas → appel correct connectWifi(host, port)
                    connectionVm.connectWifi(h, p)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled  = !connecting
            ) {
                Text(if (connecting) "Connexion en cours…" else "Connecter")
            }

            OutlinedButton(
                onClick  = { connectionVm.disconnect("Déconnecté.") },
                modifier = Modifier.fillMaxWidth(),
                enabled  = !connecting
            ) {
                Text("Déconnecter")
            }

            if (!error.isNullOrBlank()) {
                AssistChip(
                    onClick = {},
                    label   = { Text(error) }
                )
            }

            Text(
                text  = "IPs courantes : 192.168.0.10 · 192.168.4.1 · 192.168.1.10\nPort courant : 35000",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}