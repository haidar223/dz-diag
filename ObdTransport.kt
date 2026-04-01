package com.example.dz_diag

interface ObdTransport {
    suspend fun connect(): Boolean
    suspend fun disconnect()
    suspend fun send(command: String): String  // retourne la réponse brute ELM
    val isConnected: Boolean
}
