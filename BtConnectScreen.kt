package com.example.dz_diag

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.navigation.NavHostController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BtConnectScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    val context = LocalContext.current
    val adapter = remember { BluetoothAdapter.getDefaultAdapter() }

    // ----- Permissions -----
    val needsConnectPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val needsScanPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val needsLocationPermForScan = Build.VERSION.SDK_INT <= Build.VERSION_CODES.R

    fun has(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    var hasConnect by remember { mutableStateOf(!needsConnectPerm || has(Manifest.permission.BLUETOOTH_CONNECT)) }
    var hasScan by remember { mutableStateOf(!needsScanPerm || has(Manifest.permission.BLUETOOTH_SCAN)) }
    var hasLocation by remember { mutableStateOf(!needsLocationPermForScan || has(Manifest.permission.ACCESS_FINE_LOCATION)) }

    val permsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        hasConnect = !needsConnectPerm || (res[Manifest.permission.BLUETOOTH_CONNECT] == true)
        hasScan = !needsScanPerm || (res[Manifest.permission.BLUETOOTH_SCAN] == true)
        hasLocation = !needsLocationPermForScan || (res[Manifest.permission.ACCESS_FINE_LOCATION] == true)
    }

    fun requestNeededPerms() {
        val list = buildList {
            if (needsConnectPerm) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (needsScanPerm) add(Manifest.permission.BLUETOOTH_SCAN)
            if (needsLocationPermForScan) add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (list.isNotEmpty()) permsLauncher.launch(list.toTypedArray())
    }

    // ----- Enable bluetooth -----
    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    // ----- Bonded / discovered devices -----
    val canListBonded = hasConnect
    val canScan = hasScan && hasLocation

    var discovered by remember { mutableStateOf<Map<String, BluetoothDevice>>(emptyMap()) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }

    fun startDiscovery() {
        scanError = null

        if (adapter == null) {
            scanError = "Bluetooth indisponible sur cet appareil."
            return
        }
        if (!adapter.isEnabled) {
            scanError = "Bluetooth désactivé. Active-le d'abord."
            return
        }
        if (!canScan) {
            scanError = "Permission scan requise (et localisation sur Android ≤ 11)."
            return
        }

        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            discovered = emptyMap()
            scanning = adapter.startDiscovery()
            if (!scanning) scanError = "Impossible de démarrer le scan (startDiscovery=false)."
        } catch (e: Exception) {
            scanning = false
            scanError = "Erreur scan: ${e.message ?: "inconnue"}"
        }
    }

    fun stopDiscovery() {
        try { adapter?.cancelDiscovery() } catch (_: Exception) {}
        scanning = false
    }

    DisposableEffect(adapter, canScan) {
        if (adapter == null) return@DisposableEffect onDispose { }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val a = intent?.action ?: return
                when (a) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        if (dev != null) {
                            discovered = discovered.toMutableMap().apply { put(dev.address, dev) }
                        }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning = false
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }

        try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(receiver, filter)
            }
        } catch (_: Exception) {}

        onDispose {
            try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
        }
    }

    LaunchedEffect(Unit) {
        hasConnect = !needsConnectPerm || has(Manifest.permission.BLUETOOTH_CONNECT)
        hasScan = !needsScanPerm || has(Manifest.permission.BLUETOOTH_SCAN)
        hasLocation = !needsLocationPermForScan || has(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    val bonded: List<BluetoothDevice> = remember(canListBonded, adapter) {
        if (!canListBonded) emptyList() else adapter?.bondedDevices?.toList() ?: emptyList()
    }

    Scaffold(
        topBar = { CenterAlignedTopAppBar(title = { Text("Connexion Bluetooth ELM327") }) }
    ) { inner ->
        Column(
            Modifier.padding(inner).fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (adapter == null) {
                Text("❌ Bluetooth indisponible sur ce téléphone.")
                return@Column
            }

            if (!hasConnect || (!hasScan && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) || (!hasLocation && needsLocationPermForScan)) {
                Text("⚠️ Permissions Bluetooth requises.")
                Button(onClick = { requestNeededPerms() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Autoriser")
                }
                Text(
                    "Note: sur Android ≤ 11, la localisation est demandée pour le scan Bluetooth.",
                    style = MaterialTheme.typography.bodySmall
                )
                return@Column
            }

            if (!adapter.isEnabled) {
                Text("⚠️ Bluetooth désactivé.")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Activer") }

                    OutlinedButton(
                        onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Réglages") }
                }
                return@Column
            }

            Text("1) Appaire ton ELM327 dans les réglages Bluetooth (si pas déjà fait).")
            Text("2) Choisis-le dans la liste 'Appareils appairés'.")

            Spacer(Modifier.height(6.dp))

            Text("Appareils appairés", style = MaterialTheme.typography.titleMedium)
            if (bonded.isEmpty()) {
                Text("Aucun appareil appairé trouvé.")
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Ouvrir les réglages Bluetooth") }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(bonded) { dev ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                stopDiscovery()
                                connectionVm.connectBt(dev)
                            }
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(dev.name ?: "Sans nom")
                                Text(dev.address, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Text("Scan (optionnel)", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { startDiscovery() },
                    enabled = !scanning && !connectionVm.isConnecting,
                    modifier = Modifier.weight(1f)
                ) { Text(if (scanning) "Scan..." else "Scanner") }

                OutlinedButton(
                    onClick = { stopDiscovery() },
                    enabled = scanning,
                    modifier = Modifier.weight(1f)
                ) { Text("Stop") }
            }

            scanError?.let { AssistChip(onClick = { }, label = { Text(it) }) }

            if (discovered.isNotEmpty()) {
                Text("Trouvés: ${discovered.size}")
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(discovered.values.toList().sortedBy { it.name ?: it.address }) { dev ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                            }
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(dev.name ?: "Sans nom")
                                Text(dev.address, style = MaterialTheme.typography.bodySmall)
                                Text("(Clique pour ouvrir les réglages et appairer)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { connectionVm.disconnect() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !connectionVm.isConnecting
            ) { Text("Déconnecter") }

            val state = when {
                connectionVm.isBtConnected -> "✅ Bluetooth connecté (réel)"
                connectionVm.isWifiConnected -> "✅ Wi‑Fi connecté (réel)"
                connectionVm.isDemoMode -> "🟡 Démo"
                else -> "🔴 Non connecté"
            }
            Text("État: $state")
        }
    }
}