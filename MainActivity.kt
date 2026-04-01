package com.example.dz_diag

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.navigation.compose.rememberNavController
import com.example.dz_diag.ui.theme.BTHdiagTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            BTHdiagTheme {
                val navController = rememberNavController()
                AppNavigation(navController)
            }
        }
    }
}
