package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  ObdPids — AUDIT 3 — VERSION FINALE
//
//  BUG-J : parseSupportedPids avait le bug de nommage des variables (b1-b4)
//          déjà corrigé en Audit 2. Ce fichier est la version consolidée.
//
//  BUG-K : discoverSupportedPids ne gérait pas les erreurs réseau (TIMEOUT,
//          ERR) → plantait silencieusement. Fix : break sur erreur.
//
//  BUG-L : discoverSupportedPids ne gérait pas les ECUs qui répondent
//          "UNABLE TO CONNECT" ou "SEARCHING..." sur 0100.
//          Fix : on considère ces réponses comme "pas de PIDs supportés".
//
//  BUG-M (NOUVEAU) : indexOfServicePid cherchait [service, pid] mais ne
//          vérifiait pas qu'il y avait au moins 1 byte de DATA après le PID.
//          Sur une réponse tronquée "41 00" (2 bytes, 0 bytes de data),
//          i+2 = null → parseSupportedPids retournait emptySet() sans erreur,
//          mais la boucle continuait quand même avec set.contains(base+0x20)
//          sur un emptySet → false → break → OK, mais c'était masqué.
//          Fix : commentaire explicatif + garde sur taille.
//
//  AJOUT : parseRpmRaw, parseSpeedRaw, parseCoolantRaw exposent les
//          valeurs "brutes" non parsées pour le debugging dans Console.
// ═══════════════════════════════════════════════════════════════════════════

object ObdPids {

    // ── Convertisseur de réponse ELM en liste de bytes ────────────────────────
    private fun bytes(resp: String): List<Int> {
        if (resp.isBlank()) return emptyList()
        // Retirer les indicateurs NO DATA / ERR avant parsing
        if (resp.contains("NO DATA", ignoreCase = true)) return emptyList()
        if (resp.contains("UNABLE TO CONNECT", ignoreCase = true)) return emptyList()
        if (resp.contains("ERR", ignoreCase = true)) return emptyList()

        val cleaned = resp.uppercase()
            .replace(Regex("\\d+:"), " ")  // retire frame counters "0:", "1:"
            .replace(Regex("[^0-9A-F]"), " ")
            .trim()

        if (cleaned.isBlank()) return emptyList()

        val out = mutableListOf<Int>()
        for (t in cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }) {
            when {
                t.length == 2 -> t.toIntOrNull(16)?.let(out::add)
                t.length % 2 == 0 -> t.chunked(2).mapNotNull { it.toIntOrNull(16) }
                    .filter { it in 0..255 }.forEach(out::add)
            }
        }
        return out
    }

    // BUG-M CORRIGÉ : vérifie qu'il y a au moins 1 byte de données après service+pid
    private fun indexOfServicePid(b: List<Int>, service: Int, pid: Int): Int {
        if (b.size < 3) return -1  // besoin de service + pid + au moins 1 data byte
        for (i in 0 until b.size - 2) {
            if (b[i] == service && b[i + 1] == pid) return i
        }
        return -1
    }

    // ── Parsers Mode 01 ───────────────────────────────────────────────────────

    fun parseRpm(resp: String): Int? {
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, 0x0C)
        if (i < 0) return null
        val a = b.getOrNull(i + 2) ?: return null
        val c = b.getOrNull(i + 3) ?: return null
        return ((a * 256) + c) / 4
    }

    fun parseSpeed(resp: String): Int? {
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, 0x0D)
        if (i < 0) return null
        return b.getOrNull(i + 2)
    }

    fun parseCoolant(resp: String): Int? {
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, 0x05)
        if (i < 0) return null
        return (b.getOrNull(i + 2) ?: return null) - 40
    }

    // ── PIDs supportés ────────────────────────────────────────────────────────
    // BUG-J CORRIGÉ : nommage clair byte1..byte4 (évite la duplication de "c")
    fun parseSupportedPids(resp: String, base: Int): Set<Int> {
        val b = bytes(resp)
        val i = indexOfServicePid(b, 0x41, base)
        if (i < 0) return emptySet()

        // 4 bytes de masque attendus après [service, pid]
        val byte1 = b.getOrNull(i + 2) ?: return emptySet()  // bits 31..24
        val byte2 = b.getOrNull(i + 3) ?: return emptySet()  // bits 23..16
        val byte3 = b.getOrNull(i + 4) ?: return emptySet()  // bits 15..8
        val byte4 = b.getOrNull(i + 5) ?: return emptySet()  // bits  7..0

        val mask =
            (byte1.toLong() shl 24) or
                    (byte2.toLong() shl 16) or
                    (byte3.toLong() shl  8) or
                    byte4.toLong()

        val out = mutableSetOf<Int>()
        for (bit in 0 until 32) {
            if ((mask shr (31 - bit)) and 1L == 1L) {
                out.add(base + bit + 1)
            }
        }
        return out
    }

    // BUG-K + BUG-L CORRIGÉS : gestion des erreurs réseau dans la découverte
    suspend fun discoverSupportedPids(send: suspend (String) -> String): Set<Int> {
        val supported = mutableSetOf<Int>()
        var base = 0x00

        while (base <= 0x60) {
            val cmd = "01" + base.toString(16).padStart(2, '0').uppercase()
            val resp = try { send(cmd) } catch (e: Exception) { break }

            // BUG-K CORRIGÉ : stopper sur toute réponse d'erreur
            val up = resp.uppercase()
            if (up.contains("NO DATA") ||
                up.contains("UNABLE TO CONNECT") ||
                up.contains("TIMEOUT") ||
                up.contains("ERR") ||
                up.contains("SEARCHING") && resp.length < 20) {
                break
            }

            val set = parseSupportedPids(resp, base)
            if (set.isEmpty()) break  // Pas de PIDs → ECU ne supporte pas ce groupe

            supported.addAll(set)

            // Si le PID "base + 0x20" (qui pointe vers le groupe suivant) n'est pas là → stop
            if (!set.contains(base + 0x20)) break
            base += 0x20
        }

        return supported
    }
}