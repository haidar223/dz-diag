package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  ObdParser — AUDIT 2 — VERSION FINALE CORRIGÉE
//
//  BUG-16 CORRIGÉ : parseVin skippait le byte compteur 0x01..0x09 mais
//  sur les réponses CAN multi-frame, ce byte est parfois absent.
//  Sur ISO9141, la réponse peut avoir le format :
//    "49 02 57 42 41 33 ..." (pas de byte compteur)
//  vs CAN : "49 02 01 57 42 41 ..." (avec byte compteur 01)
//  Fix : on cherche le premier byte ASCII valide après "4902" et on le
//  skip seulement s'il est dans [0x01..0x09] ET le suivant n'est pas ASCII.
//
//  BUG-17 CORRIGÉ : extractModePidBytes faisait clean() puis replace(" ","")
//  mais clean() remplace NO DATA par espace → "NO DATA" disparaît et on
//  cherche quand même le pattern → faux positif possible.
//  Fix : vérifier NO DATA/ERROR avant toute extraction.
//
//  BUG-18 CORRIGÉ : parseDtcs dans ObdParser cherchait "43" en hex string
//  mais si la réponse contient "SEARCHING..." on a "EARCHING" qui peut
//  contenir "43" par coïncidence dans la représentation hex.
//  Fix : on clean d'abord, PUIS on cherche.
// ═══════════════════════════════════════════════════════════════════════════

object ObdParser {

    fun clean(raw: String): String {
        return raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(">", " ")
            .replace("SEARCHING...", " ", ignoreCase = true)
            .replace("BUS INIT...", " ", ignoreCase = true)
            .replace("NO DATA", " ", ignoreCase = true)
            .replace("UNABLE TO CONNECT", " ", ignoreCase = true)
            .replace("ERR", " ", ignoreCase = true)
            .trim()
    }

    // BUG-17 CORRIGÉ : check NO DATA avant extraction
    fun extractModePidBytes(raw: String, mode: Int, pid: Int): List<Int>? {
        if (raw.contains("NO DATA", ignoreCase = true)) return null
        if (raw.contains("UNABLE TO CONNECT", ignoreCase = true)) return null
        if (raw.contains("ERR", ignoreCase = true)) return null

        val s = clean(raw).replace(" ", "")
        val modeHex = mode.toString(16).padStart(2, '0').uppercase()
        val pidHex  = pid.toString(16).padStart(2, '0').uppercase()
        val idx = s.indexOf(modeHex + pidHex)
        if (idx == -1) return null
        val payload = s.substring(idx + 4)
        val out = mutableListOf<Int>()
        var i = 0
        while (i + 1 < payload.length) {
            val v = payload.substring(i, i + 2).toIntOrNull(16) ?: break
            out.add(v); i += 2
        }
        return out
    }

    // BUG-18 CORRIGÉ : clean avant recherche de "43"
    fun parseDtcs(raw: String): List<String> {
        if (raw.contains("NO DATA", ignoreCase = true)) return emptyList()
        val s = clean(raw).replace(" ", "")
        val idx = s.indexOf("43")
        if (idx == -1) return emptyList()
        val bytes = s.substring(idx + 2).chunked(2).mapNotNull { it.toIntOrNull(16) }
        val dtcs = mutableListOf<String>()
        var i = 0
        while (i + 1 < bytes.size) {
            val a = bytes[i]; val b = bytes[i + 1]
            if (a == 0 && b == 0) break
            dtcs.add(decodeDtc(a, b)); i += 2
        }
        return dtcs
    }

    private fun decodeDtc(a: Int, b: Int): String {
        val letter = when ((a and 0xC0) shr 6) { 0 -> 'P'; 1 -> 'C'; 2 -> 'B'; else -> 'U' }
        return "" + letter +
                ((a and 0x30) shr 4) +
                (a and 0x0F).toString(16).uppercase() +
                ((b and 0xF0) shr 4).toString(16).uppercase() +
                (b and 0x0F).toString(16).uppercase()
    }

    // ── parseVin — robuste à tous les formats ELM327 ─────────────────────────
    //
    //  Format CAN (ATH0) :  "49 02 01 57 42 41 33 41 35 47 35 39 44 4E 50 32 36 30 38 32"
    //  Format CAN (ATH1) :  "014\n0: 49 02 01 57 42 41\n1: 33 41 35 47 35 39 44\n2: 4E 50 32 36 30 38 32"
    //  Format ISO9141   :   "49 02 57 42 41 33 41 35 47 35 39 44 4E 50 32 36 30 38 32"  (sans byte compteur)
    //  Format compact   :   "4902015742413341354735394E503236303832"

    fun parseVin(raw: String): String? {
        // Nettoyage : retire frame counters, sauts de ligne, ">"
        val cleaned = raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(">", " ")
            .replace(Regex("\\b\\d+:\\s*"), " ")
            .replace("SEARCHING...", " ", ignoreCase = true)
            .trim()

        val hex = cleaned.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        if (hex.length < 8) return null

        val idx = hex.indexOf("4902")
        if (idx < 0) return null

        var payload = hex.substring(idx + 4)

        // BUG-16 CORRIGÉ : skip byte compteur seulement si présent (CAN) et non ASCII
        // Le byte compteur CAN est 0x01..0x09 et n'est jamais un char VIN valide.
        // Sur ISO9141, le prochain byte est directement le VIN (0x57='W', 0x56='V', etc.)
        if (payload.length >= 4) {
            val firstByte = payload.substring(0, 2).toIntOrNull(16) ?: 0
            val secondByte = payload.substring(2, 4).toIntOrNull(16) ?: 0
            // Byte compteur = 0x01..0x09 ET le suivant est ASCII printable (VIN char)
            if (firstByte in 0x01..0x09 && secondByte in 0x20..0x7E) {
                payload = payload.substring(2)
            }
        }

        val bytes = payload.chunked(2).mapNotNull { chunk ->
            if (chunk.length == 2) chunk.toIntOrNull(16) else null
        }

        // Garde les bytes ASCII VIN valides (lettres et chiffres, pas I/O/Q)
        val vin = bytes
            .filter { it in 0x30..0x5A }  // '0'..'Z'
            .map { it.toChar() }
            .joinToString("")
            .replace(Regex("[^A-HJ-NPR-Z0-9]"), "")
            .trim()

        return when {
            vin.length >= 17 -> vin.take(17)
            vin.length >= 11 -> vin
            else -> null
        }
    }

    fun parseEcuName(raw: String): String? {
        val hex = raw.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val idx = hex.indexOf("490A")
        if (idx < 0) return null
        val payload = hex.substring(idx + 4)
        val bytes = payload.chunked(2).mapNotNull { it.toIntOrNull(16) }
        val name = bytes.filter { it in 0x20..0x7E }.map { it.toChar() }.joinToString("").trim()
        return name.takeIf { it.length >= 2 }
    }

    fun parseCalibrationId(raw: String): String? {
        val hex = raw.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val idx = hex.indexOf("4904")
        if (idx < 0) return null
        val payload = hex.substring(idx + 4)
        val bytes = payload.chunked(2).mapNotNull { it.toIntOrNull(16) }
        val calId = bytes.filter { it in 0x20..0x7E }.map { it.toChar() }.joinToString("").trim()
        return calId.takeIf { it.length >= 2 }
    }

    fun parseCvn(raw: String): String? {
        val hex = raw.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val idx = hex.indexOf("4906")
        if (idx < 0) return null
        val payload = hex.substring(idx + 4)
        val bytes = payload.chunked(2).mapNotNull { it.toIntOrNull(16) }.take(4)
        if (bytes.size < 4) return null
        return bytes.joinToString("") { it.toString(16).padStart(2, '0').uppercase() }
    }
}