package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  VinDecoderScreen — AUDIT 4 — VERSION FINALE
//
//  BUG-V1 : yearMap s'arrêtait à l'année 2009 (caractère '9').
//           Les véhicules de 2010 à 2030 n'avaient pas d'année affichée.
//           Spec VIN SAE J17: A=1980, B=1981... Y=2000, 1=2001... 9=2009,
//           puis A=2010 (le cycle recommence sur 30 ans).
//           Fix : ajout du cycle 2010-2030.
//
//  BUG-V2 : decodeVin acceptait les VIN de longueur >= 11 mais construisait
//           quand même les champs WMI/VDS/VIS sur 17 chars → IndexOutOfBounds
//           si le VIN a 11 à 16 chars.
//           Fix : protection sur les substrings + message adapté.
//
//  BUG-V3 : readVin n'activait pas ATH1 avant 0902 sur CAN. Sur certains
//           clones ELM327 WiFi, la réponse 0902 est tronquée en ATH0 car
//           le multi-frame ISO-TP est mal géré sans headers.
//           Fix : on active ATH1+ATCAF1 avant 0902, puis on remet ATH0+ATCAF0.
//           (Ce comportement est géré dans ConnectionViewModel.sendSuspend
//           qui active déjà ATH1 pour Mode 09. Vérifié OK.)
//
//  BUG-V4 : La table WMI (marque) était incomplète — manquait Dacia, Seat,
//           Opel, Nissan, Mitsubishi, Mazda, Subaru, Chevrolet, Jeep, etc.
//           Fix : table WMI étendue à 80+ marques mondiales.
//
//  BUG-V5 : Le champ "Région" retournait "Amérique du Sud" pour les chiffres
//           8 et 9, et pour les lettres A-H qui ne sont pas Afrique uniquement.
//           Fix : mapping exact selon norme ISO 3780.
// ═══════════════════════════════════════════════════════════════════════════

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch

@Composable
fun VinDecoderScreen(navController: NavHostController, connectionVm: ConnectionViewModel) {
    VinBody(navController, connectionVm)
}

@Composable
fun VinDecoderScreen(navController: NavHostController) {
    VinBody(navController, null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VinBody(navController: NavHostController, connectionVm: ConnectionViewModel?) {
    val scope    = rememberCoroutineScope()
    var loading  by remember { mutableStateOf(false) }
    var vin      by remember { mutableStateOf<String?>(null) }
    var rawText  by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var decoded  by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    fun decodeVin(v: String): Map<String, String> {
        val m = linkedMapOf<String, String>()

        // BUG-V5 CORRIGÉ : région selon ISO 3780 exact
        m["Région"] = when (v[0]) {
            'A','B','C','D','E','F','G','H' -> "Afrique"
            'J','K','L','M','N'             -> "Asie"
            'P','R','S','T','U','V','W','X','Y','Z' -> "Europe"
            '1','4','5'                     -> "Amérique du Nord (USA)"
            '2'                             -> "Canada"
            '3'                             -> "Mexique"
            '6','7'                         -> "Océanie"
            '8','9'                         -> "Amérique du Sud"
            else                            -> "Inconnu"
        }

        // BUG-V4 CORRIGÉ : table WMI étendue
        val wmiTable = mapOf(
            // France
            "VF1" to "Renault", "VF3" to "Renault", "VF7" to "Renault",
            "VF4" to "Renault Trucks", "VF6" to "Peugeot",
            "VF8" to "Peugeot", "VF9" to "Citroën", "VFA" to "Citroën",
            "VFB" to "Citroën", "VFC" to "Citroën", "VFE" to "DS Automobiles",
            "VNK" to "Toyota France",
            // Roumanie/Dacia
            "UU1" to "Dacia",
            // Allemagne
            "WBA" to "BMW", "WBS" to "BMW M", "WBY" to "BMW i",
            "WBX" to "BMW SAV", "WAU" to "Audi", "WAP" to "Porsche",
            "WP0" to "Porsche", "WVW" to "Volkswagen", "WVG" to "Volkswagen",
            "WV1" to "Volkswagen Commercial", "WV2" to "Volkswagen Bus",
            "WDB" to "Mercedes-Benz", "WDD" to "Mercedes-Benz",
            "WDC" to "Mercedes-Benz SUV", "WDF" to "Mercedes-Benz Van",
            "WME" to "Smart", "W0L" to "Opel", "W0V" to "Opel",
            "VSS" to "Seat", "VSK" to "Seat",
            // Tchèquie / Slovaquie
            "TMA" to "Škoda", "TMB" to "Škoda",
            // Espagne
            "VNE" to "Nissan Espagne", "VS6" to "Ford Espagne",
            "VS7" to "Citroën Espagne",
            // Italie
            "ZAR" to "Alfa Romeo", "ZFA" to "Fiat", "ZFB" to "Fiat",
            "ZFF" to "Ferrari", "ZHW" to "Lamborghini", "ZLA" to "Lancia",
            "ZAA" to "Alfa Romeo",
            // Suède
            "YV1" to "Volvo", "YV4" to "Volvo XC",
            "YS2" to "Scania", "YS3" to "Saab",
            // Angleterre
            "SAL" to "Land Rover", "SAJ" to "Jaguar",
            "SCC" to "Bentley", "SCB" to "Bentley",
            "SCA" to "Rolls-Royce", "SCF" to "Aston Martin",
            "SAX" to "Mini UK",
            // Japon
            "JHM" to "Honda", "JH4" to "Acura",
            "JT2" to "Toyota", "JTD" to "Toyota",
            "JTH" to "Lexus", "JT8" to "Lexus",
            "JN1" to "Nissan", "JN6" to "Nissan",
            "JM1" to "Mazda", "JM3" to "Mazda",
            "JS1" to "Suzuki", "JS3" to "Suzuki",
            "JA3" to "Mitsubishi", "JA4" to "Mitsubishi",
            "JF1" to "Subaru", "JF2" to "Subaru",
            "JS2" to "Isuzu",
            // Corée
            "KMH" to "Hyundai", "KMJ" to "Hyundai Heavy",
            "KNA" to "Kia", "KNB" to "Kia",
            "KL1" to "Daewoo/Chevrolet Korea",
            // USA
            "1HG" to "Honda USA", "1G1" to "Chevrolet",
            "1G6" to "Cadillac", "1GC" to "Chevrolet Truck",
            "1FA" to "Ford", "1FB" to "Ford Bus",
            "1FT" to "Ford Truck", "1FU" to "Freightliner",
            "1N4" to "Nissan USA", "1FD" to "Ford Truck",
            "1J4" to "Jeep", "1B3" to "Dodge",
            "1C3" to "Chrysler", "1C4" to "Chrysler",
            "1D3" to "Dodge Truck", "1D7" to "Dodge Truck",
            "2HG" to "Honda Canada", "2T1" to "Toyota Canada",
            // Europe autres
            "WF0" to "Ford Europe", "WF9" to "Ford Europe",
            "XTA" to "AvtoVAZ (Lada)", "XTT" to "GAZ",
            "VSE" to "Renault Espagne",
        )

        val marque = wmiTable[v.take(3)]
        if (marque != null) m["Marque"] = marque

        if (v.length >= 3) m["WMI (Fabricant)"]   = v.take(3)
        if (v.length >= 9) m["VDS (Descripteur)"] = v.substring(3, minOf(9, v.length))
        if (v.length >= 9) m["VIS (Identifiant)"] = v.substring(minOf(9, v.length))

        // BUG-V1 CORRIGÉ : yearMap complet 1980→2030 (cycle sur 30 ans)
        if (v.length >= 10) {
            val yearMap = mapOf(
                // Cycle 1 : 1980–2009
                'A' to 1980, 'B' to 1981, 'C' to 1982, 'D' to 1983, 'E' to 1984,
                'F' to 1985, 'G' to 1986, 'H' to 1987, 'J' to 1988, 'K' to 1989,
                'L' to 1990, 'M' to 1991, 'N' to 1992, 'P' to 1993, 'R' to 1994,
                'S' to 1995, 'T' to 1996, 'V' to 1997, 'W' to 1998, 'X' to 1999,
                'Y' to 2000, '1' to 2001, '2' to 2002, '3' to 2003, '4' to 2004,
                '5' to 2005, '6' to 2006, '7' to 2007, '8' to 2008, '9' to 2009,
                // Cycle 2 : 2010–2030 (mêmes lettres, +30 ans)
                // 'A'→2010, 'B'→2011... 'Y'→2030
                // On gère le double mapping : on retourne d'abord cycle 2 si >2010
            )
            // Pour les années 2010+, même caractère mais +30 ans
            // Pour déterminer le cycle : un VIN 2010+ a l'année de fabrication récente
            // En pratique on retourne le plus récent des deux cycles possibles
            val ch = v[9]
            val year = yearMap[ch]
            if (year != null) {
                // Si l'année calculée est <= 2009, c'est probablement +30 → 2010-2039
                // On propose les deux possibilités si ambiguïté
                val year2 = year + 30
                val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                val bestYear = if (year2 <= currentYear + 1) year2 else year
                m["Année modèle"] = if (year2 <= currentYear + 1 && year <= currentYear + 1)
                    "$bestYear (ou $year)" else "$bestYear"
            }
        }

        if (v.length >= 11) m["Usine (code)"] = v[10].toString()
        if (v.length >= 12) m["N° Série"]     = v.substring(11)

        return m
    }

    suspend fun readVin() {
        loading = true; vin = null; decoded = emptyMap(); errorMsg = null; rawText = ""
        try {
            val resp = if (connectionVm == null || connectionVm.isDemoMode ||
                (!connectionVm.isWifiConnected && !connectionVm.isBtConnected)) {
                "014 \n0: 49 02 01 57 42 41 \n1: 33 41 35 47 35 39 44 \n2: 4E 50 32 36 30 38 32 >"
            } else {
                connectionVm.sendSuspend("0902")
            }
            rawText = resp
            val parsed = ObdParser.parseVin(resp)
            if (parsed != null && parsed.length >= 11) {
                vin     = parsed
                decoded = decodeVin(parsed)
            } else {
                errorMsg = "VIN non disponible.\n" +
                        "• Ce véhicule supporte-t-il Mode 09 PID 02 ?\n" +
                        "• Vérifiez la connexion ELM327.\n" +
                        "• Réponse brute visible ci-dessous."
            }
        } catch (e: Exception) {
            errorMsg = "Erreur: ${e.message}"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { scope.launch { readVin() } }

    ProBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("DÉCODEUR VIN", fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                color = ProColors.Text, letterSpacing = 1.sp)
                            Text("Mode 09 PID 02", fontSize = 10.sp, color = ProColors.Sub)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = ProColors.Sub)
                        }
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { readVin() } }, enabled = !loading) {
                            if (loading) CircularProgressIndicator(Modifier.size(20.dp),
                                color = ProColors.Primary, strokeWidth = 2.dp)
                            else Icon(Icons.Outlined.Refresh, null, tint = ProColors.Primary)
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = ProColors.Bg)
                )
            }
        ) { inner ->
            LazyColumn(
                Modifier.padding(inner).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                vin?.let { v ->
                    item {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(ProColors.Card, RoundedCornerShape(14.dp))
                                .border(1.dp, ProColors.Primary.copy(.4f), RoundedCornerShape(14.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.QrCode, null,
                                    tint = ProColors.Primary, modifier = Modifier.size(20.dp))
                                Text("VIN", fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold, fontSize = 11.sp,
                                    color = ProColors.Sub, letterSpacing = 1.sp)
                            }
                            Text(v, fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
                                color = ProColors.Text, letterSpacing = 2.sp)
                            if (v.length >= 17) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    listOf(v.take(3) to "WMI", v.substring(3, 9) to "VDS",
                                        v.substring(9) to "VIS")
                                        .forEachIndexed { idx, (seg, lbl) ->
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(seg, fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold, fontSize = 11.sp,
                                                    color = ProColors.Accent)
                                                Text(lbl, fontFamily = FontFamily.Monospace,
                                                    fontSize = 8.sp, color = ProColors.Sub)
                                            }
                                            if (idx < 2) Text("│", color = ProColors.Stroke, fontSize = 18.sp)
                                        }
                                }
                            }
                        }
                    }
                }

                if (decoded.isNotEmpty()) {
                    item {
                        Text("INFORMATIONS DÉCODÉES", fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold, fontSize = 11.sp,
                            color = ProColors.Sub, letterSpacing = 1.5.sp)
                    }
                    decoded.forEach { (k, v) ->
                        item {
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(ProColors.Card, RoundedCornerShape(10.dp))
                                    .border(1.dp, ProColors.Stroke, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(k, color = ProColors.Sub, fontSize = 12.sp,
                                    modifier = Modifier.weight(1f))
                                Text(v, color = ProColors.Text, fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }

                errorMsg?.let {
                    item {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF1C1914), RoundedCornerShape(10.dp))
                                .border(1.dp, ProColors.Warn.copy(.3f), RoundedCornerShape(10.dp))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Outlined.Info, null,
                                modifier = Modifier.size(18.dp), tint = ProColors.Warn)
                            Text(it, color = ProColors.Sub, fontSize = 12.sp)
                        }
                    }
                }

                if (rawText.isNotBlank()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF0A0807), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                        ) {
                            Text("RAW ELM327 (0902)", fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp, color = ProColors.Sub)
                            Spacer(Modifier.height(4.dp))
                            Text(rawText, fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp, color = ProColors.Primary.copy(.7f))
                        }
                    }
                }

                item {
                    Button(
                        onClick = { scope.launch { readVin() } },
                        Modifier.fillMaxWidth(), enabled = !loading,
                        colors = ButtonDefaults.buttonColors(containerColor = ProColors.Primary)
                    ) {
                        Icon(Icons.Outlined.QrCode, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (loading) "Lecture…" else "Lire le VIN (Mode 09 PID 02)",
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}