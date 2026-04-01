package com.example.dz_diag

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BleScreen(connectionVm: ConnectionViewModel) {
    val ctx = LocalContext.current
    val repo = remember { BleRepository(ctx) }
    val btAdapter = remember { BluetoothAdapter.getDefaultAdapter() }

    fun has(perm: String) =
        ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    val needsBtPerms = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val needsLocation = Build.VERSION.SDK_INT <= Build.VERSION_CODES.R

    var hasScanPerm by remember { mutableStateOf(!needsBtPerms || has(Manifest.permission.BLUETOOTH_SCAN)) }
    var hasConnectPerm by remember { mutableStateOf(!needsBtPerms || has(Manifest.permission.BLUETOOTH_CONNECT)) }
    var hasLocationPerm by remember { mutableStateOf(!needsLocation || has(Manifest.permission.ACCESS_FINE_LOCATION)) }

    val permsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        hasScanPerm = !needsBtPerms || (res[Manifest.permission.BLUETOOTH_SCAN] == true)
        hasConnectPerm = !needsBtPerms || (res[Manifest.permission.BLUETOOTH_CONNECT] == true)
        hasLocationPerm = !needsLocation || (res[Manifest.permission.ACCESS_FINE_LOCATION] == true)
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    var scanning by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<Map<String, BleDeviceItem>>(emptyMap()) }

    var serviceUuidText by remember { mutableStateOf("") }
    var writeUuidText by remember { mutableStateOf("") }
    var notifyUuidText by remember { mutableStateOf("") }

    fun addDevice(d: BleDeviceItem) {
        devices = devices.toMutableMap().apply { put(d.address, d) }
    }

    fun requestPerms() {
        val wanted = buildList {
            if (needsBtPerms) add(Manifest.permission.BLUETOOTH_SCAN)
            if (needsBtPerms) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (needsLocation) add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (wanted.isNotEmpty()) permsLauncher.launch(wanted.toTypedArray())
    }

    fun parseUuidOrNull(raw: String): UUID? {
        val value = raw.trim()
        if (value.isBlank()) return null
        return UUID.fromString(value)
    }

    DisposableEffect(Unit) {
        onDispose { repo.stopScan() }
    }

    LaunchedEffect(Unit) {
        hasScanPerm = !needsBtPerms || has(Manifest.permission.BLUETOOTH_SCAN)
        hasConnectPerm = !needsBtPerms || has(Manifest.permission.BLUETOOTH_CONNECT)
        hasLocationPerm = !needsLocation || has(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Connexion BLE") }) }
    ) { inner ->
        Column(
            modifier = Modifier
                .padding(inner)
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Utilise cet écran pour les modules BLE type NUS / HM-10 / UART transparent. " +
                        "Laisse les UUID vides pour l'auto-détection.",
                style = MaterialTheme.typography.bodySmall
            )

            if (!hasScanPerm || !hasConnectPerm || !hasLocationPerm) {
                Text("Permissions BLE requises.")
                Button(onClick = { requestPerms() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Autoriser")
                }
            }

            if (btAdapter == null) {
                Text("Bluetooth indisponible sur cet appareil.")
                return@Column
            }

            if (!btAdapter.isEnabled) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Activer Bluetooth")
                    }

                    OutlinedButton(
                        onClick = { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Réglages")
                    }
                }
            }

            OutlinedTextField(
                value = serviceUuidText,
                onValueChange = { serviceUuidText = it },
                label = { Text("Service UUID (optionnel)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = writeUuidText,
                onValueChange = { writeUuidText = it },
                label = { Text("Write / RX UUID (optionnel)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = notifyUuidText,
                onValueChange = { notifyUuidText = it },
                label = { Text("Notify / TX UUID (optionnel)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    enabled = !scanning && hasScanPerm && hasConnectPerm && hasLocationPerm,
                    onClick = {
                        error = null
                        devices = emptyMap()
                        scanning = true
                        repo.startScan(
                            onDevice = { addDevice(it) },
                            onError = {
                                error = it
                                scanning = false
                            }
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (scanning) "Scan..." else "Scanner")
                }

                OutlinedButton(
                    enabled = scanning,
                    onClick = {
                        repo.stopScan()
                        scanning = false
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Stop")
                }
            }

            Text(
                when {
                    connectionVm.isConnecting -> "Connexion en cours..."
                    connectionVm.isBtConnected -> "Bluetooth/BLE connecté"
                    connectionVm.isDemoMode -> "Mode démo"
                    else -> "Non connecté"
                }
            )

            error?.let { Text("❌ $it") }
            connectionVm.lastError?.takeIf { it.isNotBlank() }?.let { Text("⚠️ $it") }

            if (devices.isEmpty()) {
                Text(if (scanning) "Scan BLE en cours..." else "Aucun périphérique détecté.")
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(devices.values.toList().sortedByDescending { it.rssi }) { d ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(d.name, style = MaterialTheme.typography.titleMedium)
                                Text(d.address)
                                Text("RSSI: ${d.rssi}")
                                Spacer(Modifier.height(8.dp))

                                Button(
                                    onClick = {
                                        try {
                                            val uuids = BleUuids(
                                                serviceUuid = parseUuidOrNull(serviceUuidText),
                                                writeUuid = parseUuidOrNull(writeUuidText),
                                                notifyUuid = parseUuidOrNull(notifyUuidText)
                                            )
                                            repo.stopScan()
                                            scanning = false
                                            connectionVm.connectBle(ctx, d.device, uuids)
                                        } catch (_: IllegalArgumentException) {
                                            error = "UUID invalide. Format attendu : xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !connectionVm.isConnecting
                                ) {
                                    Text("Se connecter")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}