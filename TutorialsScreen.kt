package com.example.dz_diag


import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController

@Composable
fun TutorialsScreen(navController: NavHostController) {
    BaseScreen(
        navController = navController,
        title = "Tutoriels",
        subtitle = "Aide rapide / étapes de connexion"
    ) {
        Text("À implémenter : guide pas à pas + images")
    }
}
