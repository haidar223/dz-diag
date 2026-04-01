package com.example.dz_diag

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController

// Ce fichier est un stub de compatibilité.
// Les vrais écrans sont ReadinessScreen et Mode06Screen.
@Composable
fun AdvancedDiagScreen(
    navController: NavHostController,
    connectionVm: ConnectionViewModel
) {
    ReadinessScreen(navController, connectionVm)
}