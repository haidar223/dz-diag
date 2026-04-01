package com.example.dz_diag


import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DtcItem(
    val code: String,
    val description: String,
    val status: String,
    val time: String
)

class DtcRepository {

    // Mode demo pour l’instant
    private var data: MutableList<DtcItem> = mutableListOf(
        DtcItem("P0133", "O2 Sensor Circuit Slow Response (Bank 1 Sensor 1)", "Confirmed", now()),
        DtcItem("P0300", "Random/Multiple Cylinder Misfire Detected", "Stored", now()),
        DtcItem("P0420", "Catalyst System Efficiency Below Threshold (Bank 1)", "Pending", now())
    )

    fun getAll(): List<DtcItem> = data.toList()

    fun addDemoCode() {
        data.add(DtcItem("P0101", "Mass or Volume Air Flow Circuit Range/Performance", "Stored", now()))
    }

    fun clearAll() {
        data.clear()
    }

    private fun now(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return fmt.format(Date())
    }
}
