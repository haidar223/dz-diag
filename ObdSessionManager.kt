package com.example.dz_diag

/**
 * Ancien manager (legacy).
 * Maintenant le LiveData est géré directement par LiveDataViewModel + connectionVm.sendSuspend().
 *
 * On garde cette classe seulement pour éviter des erreurs de compilation si elle est encore référencée.
 */
object ObdSessionManager {

    fun start(
        connectionVm: ConnectionViewModel,
        onRaw: (String) -> Unit = {}
    ) {
        // No-op (le Live est géré ailleurs)
        onRaw("ObdSessionManager: disabled (LiveDataViewModel used).")
    }

    fun stop() {
        // No-op
    }
}