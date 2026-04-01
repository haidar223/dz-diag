package com.example.dz_diag

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable

object Routes {
    const val DASHBOARD  = "dashboard"
    const val CONNECT    = "connect"
    const val WIFI       = "wifi_connect"
    const val BT         = "bt_connect"
    const val LIVE_PRO   = "live_pro"
    const val CAPS       = "caps"
    const val BLE        = "ble"
    const val DTC        = "dtc"
    const val CONSOLE    = "console"
    const val SETTINGS   = "settings"
    const val ABOUT      = "about"
    const val TUTORIALS  = "tutorials"
    const val ADV_DIAG   = "adv_diag"
    const val FREEZE     = "freeze"
    const val ECU        = "ecu"
    const val REPORT     = "report"
    const val VIN        = "vin"
    const val MEASURES   = "measures"
    // BUG 4 CORRIGÉ : ces 2 routes manquaient → écran About affiché à la place
    const val READINESS  = "readiness"
    const val MODE06     = "mode06"
}

@Composable
fun AppNavigation(navController: NavHostController) {
    val connectionVm: ConnectionViewModel = viewModel()
    val liveVm: LiveDataViewModel         = viewModel()

    NavHost(navController = navController, startDestination = Routes.DASHBOARD) {
        composable(Routes.DASHBOARD)  { DashboardScreen(navController, connectionVm) }
        composable(Routes.CONNECT)    { ConnectHubScreen(navController, connectionVm) }
        composable(Routes.WIFI)       { WifiConnectScreen(navController, connectionVm) }
        composable(Routes.BT)         { BtConnectScreen(navController, connectionVm) }
        composable(Routes.LIVE_PRO)   { LiveDataProScreen(navController, connectionVm) }
        composable(Routes.CAPS)       { PidCapabilitiesScreen(navController, connectionVm) }
        composable(Routes.BLE)        { BleScreen(connectionVm) }
        composable(Routes.DTC)        { DtcScreen(navController, connectionVm) }
        composable(Routes.CONSOLE)    { ConsoleScreen(navController, connectionVm) }
        composable(Routes.SETTINGS)   { SettingsScreen(navController) }
        composable(Routes.TUTORIALS)  { TutorialsScreen(navController) }

        // BUG 5 CORRIGÉ : VinDecoderScreen reçoit maintenant connectionVm
        composable(Routes.VIN)        { VinDecoderScreen(navController, connectionVm) }

        composable(Routes.REPORT)     { ReportScreen(navController, connectionVm, liveVm) }
        composable(Routes.MEASURES)   { MeasuresScreen(navController, connectionVm, liveVm) }
        composable(Routes.FREEZE)     { FreezeFrameScreen(navController, connectionVm) }

        // BUG 6 CORRIGÉ : EcuInfoScreen reçoit maintenant connectionVm (était sans)
        composable(Routes.ECU)        { EcuInfoScreen(navController, connectionVm) }

        composable(Routes.ABOUT)      { AboutScreen(navController) }
        composable(Routes.ADV_DIAG)   { AdvancedDiagScreen(navController, connectionVm) }

        // BUG 4 CORRIGÉ : nouvelles routes actives pour Moniteurs + Mode 06
        composable(Routes.READINESS)  { ReadinessScreen(navController, connectionVm) }
        composable(Routes.MODE06)     { Mode06Screen(navController, connectionVm) }
    }
}