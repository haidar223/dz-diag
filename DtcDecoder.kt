package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  DtcDecoder — VERSION ENRICHIE FINALE
//
//  NOUVEAUTÉS vs version précédente :
//  1. causes()       → causes probables du défaut (court-circuit, capteur, etc.)
//  2. symptoms()     → symptômes conducteur (voyant, perte puissance, etc.)
//  3. urgency()      → niveau d'urgence : CRITIQUE / URGENT / MODÉRÉ / INFO
//  4. system()       → système concerné : MOTEUR / ALLUMAGE / CARBURANT / etc.
//  5. canDrive()     → peut-on continuer à rouler ?
//  6. severity()     → amélioré avec plus de codes critiques
//  7. repairHint()   → conseil de réparation rapide
// ═══════════════════════════════════════════════════════════════════════════
object DtcDecoder {

    fun cleanElm(resp: String): String = resp
        .replace(">", "").replace("\r", " ").replace("\n", " ")
        .replace("SEARCHING...", "", ignoreCase = true).trim()

    private fun hexBytes(resp: String): List<Int> {
        val hex = cleanElm(resp).replace(Regex("[^0-9A-Fa-f ]"), " ").trim()
        if (hex.isBlank()) return emptyList()
        return hex.split(Regex("\\s+")).mapNotNull { it.toIntOrNull(16) }
    }

    private fun decodePairs(data: List<Int>): List<String> {
        val dtcs = mutableListOf<String>()
        var i = 0
        while (i + 1 < data.size) {
            val a = data[i]; val b = data[i + 1]; i += 2
            if (a == 0 && b == 0) continue
            val first = when ((a and 0xC0) shr 6) { 0->'P'; 1->'C'; 2->'B'; else->'U' }
            val code = "$first${(a and 0x30) shr 4}${(a and 0x0F).toString(16)}${((b and 0xF0) shr 4).toString(16)}${(b and 0x0F).toString(16)}".uppercase()
            dtcs.add(code)
        }
        return dtcs.distinct()
    }

    fun decodeDtcService(resp: String, service: Int): List<String> {
        val bytes = hexBytes(resp)
        if (bytes.isEmpty() || resp.contains("NO DATA", true)) return emptyList()
        val header = 0x40 + service
        val start = bytes.indexOfFirst { it == header }
        val data = if (start >= 0) bytes.drop(start + 1) else bytes
        return decodePairs(data)
    }

    fun decodeMode03(resp: String) = decodeDtcService(resp, 0x03)

    fun describe(code: String): String {
        val c = code.trim().uppercase()
        return dtcDb[c] ?: genericDescription(c)
    }

    // ── NOUVEAU : Urgence ─────────────────────────────────────────────────
    fun urgency(code: String): String {
        val c = code.trim().uppercase()
        return when {
            criticalCodes.contains(c)                           -> "CRITIQUE"
            c.startsWith("P0300") || c.startsWith("P030")      -> "CRITIQUE"
            c in listOf("P0016","P0017","P0606","P0524",
                "P0562","U0100","U0101","U0121","P0011","P0012") -> "CRITIQUE"
            c.startsWith("P0") || c.startsWith("P2")           -> "URGENT"
            c.startsWith("C0")                                  -> "URGENT"
            c.startsWith("P1") || c.startsWith("P3")           -> "MODÉRÉ"
            c.startsWith("B") || c.startsWith("U")             -> "INFO"
            c.startsWith("C")                                   -> "MODÉRÉ"
            else                                                -> "MODÉRÉ"
        }
    }

    // ── NOUVEAU : Peut-on rouler ? ────────────────────────────────────────
    fun canDrive(code: String): String {
        val c = code.trim().uppercase()
        return when {
            criticalCodes.contains(c)                           -> "🔴 ARRÊT IMMÉDIAT"
            c.startsWith("P030")                               -> "🟠 Rouler avec précaution"
            c in listOf("P0016","P0017","P0524","P0562")        -> "🔴 ARRÊT CONSEILLÉ"
            c.startsWith("P0") || c.startsWith("P2")           -> "🟠 Rouler avec précaution"
            c.startsWith("C0")                                  -> "🟠 Vérifier freins/ABS"
            c.startsWith("B")                                   -> "🟡 Peut rouler"
            c.startsWith("U")                                   -> "🟡 Peut rouler"
            else                                                -> "🟡 Peut rouler"
        }
    }

    // ── NOUVEAU : Système concerné ────────────────────────────────────────
    fun system(code: String): String {
        val c = code.trim().uppercase()
        if (c.length < 5) return "Inconnu"
        return when {
            c.startsWith("P0") -> when (c.substring(1, 3)) {
                "00" -> "Carburant"
                "01","02","03","04","05","06","07","08","09","10",
                "11","12","13","14","15","16","17","18","19" -> "Sonde O2 / Allumage"
                "20","21","22","23","24","25","26","27","28","29" -> "Injecteurs"
                "30","31","32","33","34","35","36","37","38","39" -> "Ratés allumage"
                "40","41","42","43","44","45","46","47","48","49" -> "Émissions / EGR"
                "50","51","52","53","54","55","56","57","58","59" -> "Capteurs vitesse"
                "60","61","62","63","64","65","66","67","68" -> "Calculateur ECU"
                "70","71","72","73","74","75","76","77","78" -> "Transmission"
                else -> "Moteur"
            }
            c.startsWith("P1") -> "Spécifique constructeur"
            c.startsWith("P2") -> "Système avancé"
            c.startsWith("C0") -> "ABS / Freins"
            c.startsWith("C1") -> "Direction / Suspension"
            c.startsWith("B0") -> "Airbags / SRS"
            c.startsWith("B1") -> "Carrosserie / Confort"
            c.startsWith("U0") -> "Réseau CAN"
            c.startsWith("U1") -> "Communication interne"
            else -> "Système inconnu"
        }
    }

    // ── NOUVEAU : Causes probables ────────────────────────────────────────
    fun causes(code: String): List<String> {
        val c = code.trim().uppercase()
        return causesDb[c] ?: genericCauses(c)
    }

    // ── NOUVEAU : Symptômes ───────────────────────────────────────────────
    fun symptoms(code: String): List<String> {
        val c = code.trim().uppercase()
        return symptomsDb[c] ?: genericSymptoms(c)
    }

    // ── NOUVEAU : Conseil réparation ──────────────────────────────────────
    fun repairHint(code: String): String {
        val c = code.trim().uppercase()
        return repairDb[c] ?: genericRepair(c)
    }

    // ── severity améliorée ────────────────────────────────────────────────
    fun severity(code: String): String {
        val c = code.trim().uppercase()
        return when (urgency(c)) {
            "CRITIQUE" -> "rouge"
            "URGENT"   -> "orange"
            "MODÉRÉ"   -> "orange"
            else       -> "jaune"
        }
    }

    fun searchUrl(code: String): String {
        val q = "${code.trim().uppercase()} OBD2 cause symptome reparation"
        return "https://www.google.com/search?q=${q.replace(" ", "+")}"
    }
    fun detailUrl(code: String) = "https://www.obd-codes.com/${code.trim().lowercase()}"
    fun youtubeUrl(code: String): String {
        val q = "${code.trim().uppercase()} OBD2 repair fix diagnostic"
        return "https://www.youtube.com/results?search_query=${q.replace(" ", "+")}"
    }

    // ── Codes critiques (arrêt immédiat) ──────────────────────────────────
    private val criticalCodes = setOf(
        "P0300","P0301","P0302","P0303","P0304","P0305","P0306","P0307","P0308",
        "P0335","P0336","P0340","P0341","P0016","P0017","P0606","P0604","P0605",
        "P0562","P0524","P0217","P0219","U0100","U0101","U0121","U0140","U0151",
        "P0011","P0012","P0021","P0022","P1600","P0602","P0603"
    )

    private fun genericDescription(code: String): String {
        if (code.length < 5) return "Code DTC invalide"
        return when (code.first()) {
            'P' -> when (code.substring(1, 2)) {
                "0" -> "Powertrain SAE — moteur/transmission"
                "1" -> "Powertrain spécifique constructeur"
                "2" -> "Powertrain SAE amélioré"
                "3" -> "Powertrain constructeur"
                else -> "Powertrain inconnu"
            }
            'C' -> "Châssis — ABS/freins/direction"
            'B' -> "Carrosserie — airbags/confort"
            'U' -> "Réseau — bus CAN/LIN"
            else -> "Code inconnu"
        }
    }

    private fun genericCauses(code: String): List<String> {
        return when {
            code.contains("O2") || (code.startsWith("P01") && code[3] in '3'..'6') ->
                listOf("Sonde O2 défectueuse", "Fuite d'échappement", "Catalyseur dégradé")
            code.startsWith("P030") ->
                listOf("Bougie usée", "Bobine d'allumage défectueuse", "Injecteur encrassé", "Fuite compression")
            code.startsWith("P01") ->
                listOf("Capteur défectueux", "Câblage endommagé", "Connecteur oxydé")
            code.startsWith("C0") ->
                listOf("Capteur ABS défectueux", "Câblage ABS", "Module ABS défaillant")
            code.startsWith("U0") ->
                listOf("Bus CAN interrompu", "Module calculateur défaillant", "Masse défectueuse")
            else ->
                listOf("Capteur défectueux", "Circuit électrique", "Connecteur corrodé")
        }
    }

    private fun genericSymptoms(code: String): List<String> {
        return when {
            code.startsWith("P030") ->
                listOf("Voyant moteur allumé", "Vibrations au ralenti", "Perte de puissance", "Surconsommation")
            code.startsWith("P01") ->
                listOf("Voyant moteur allumé", "Consommation anormale")
            code.startsWith("C0") ->
                listOf("Voyant ABS allumé", "ABS non fonctionnel")
            code.startsWith("U0") ->
                listOf("Multiples voyants allumés", "Défaillances électroniques multiples")
            else ->
                listOf("Voyant moteur allumé")
        }
    }

    private fun genericRepair(code: String): String {
        return when {
            code.startsWith("P030") -> "Vérifier les bougies, bobines et injecteurs"
            code.startsWith("P017") || code.startsWith("P017") ->
                "Scanner les corrections carburant (STFT/LTFT), vérifier les fuites d'air"
            code.startsWith("P042") -> "Vérifier le catalyseur et les sondes O2"
            code.startsWith("C0")  -> "Scanner le module ABS, vérifier les capteurs de roue"
            code.startsWith("U0")  -> "Vérifier le câblage CAN, contrôler les masses"
            else -> "Scanner avec outil de diagnostic, consulter un technicien"
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  BASE DE CAUSES — codes les plus fréquents
    // ══════════════════════════════════════════════════════════════════════
    private val causesDb: Map<String, List<String>> = mapOf(
        "P0100" to listOf("Capteur MAF défectueux","Filtre à air obstrué","Fuite conduit admission","Câblage MAF"),
        "P0101" to listOf("MAF encrassé (huile filtre)","Fuite admission d'air","Tuyau MAP fissuré"),
        "P0102" to listOf("Câblage MAF coupé","MAF défectueux","Connexion desserrée"),
        "P0103" to listOf("Court-circuit câble MAF","MAF défectueux","Problème alimentation"),
        "P0105" to listOf("Capteur MAP défectueux","Fuite dépression","Câblage MAP"),
        "P0107" to listOf("Câble MAP masse ou coupé","Capteur MAP défectueux"),
        "P0108" to listOf("Court-circuit câble MAP","Capteur MAP défectueux"),
        "P0112" to listOf("Câblage IAT coupé","Capteur IAT défectueux"),
        "P0113" to listOf("Câblage IAT masse","Capteur IAT défectueux"),
        "P0115" to listOf("Câblage ECT coupé","Capteur ECT défectueux","Liquide de refroidissement bas"),
        "P0117" to listOf("Capteur ECT court-circuit masse","Câblage ECT"),
        "P0118" to listOf("Câblage ECT coupé","Capteur ECT défectueux"),
        "P0120" to listOf("Capteur TPS défectueux","Câblage TPS","Papillon encrassé"),
        "P0121" to listOf("Capteur TPS usé","Câblage TPS intermittent"),
        "P0122" to listOf("Câblage TPS coupé","Capteur TPS défectueux"),
        "P0123" to listOf("Court-circuit TPS","Capteur TPS défectueux"),
        "P0128" to listOf("Thermostat ouvert (bloqué froid)","Capteur ECT défectueux"),
        "P0130" to listOf("Sonde O2 défectueuse","Fuite échappement avant sonde","Câblage sonde O2"),
        "P0131" to listOf("Mélange trop pauvre","Fuite d'air admission","Pression carburant basse","Sonde O2 vieillie"),
        "P0132" to listOf("Mélange trop riche","Injecteur qui fuit","Pression carburant haute","Sonde O2 défectueuse"),
        "P0133" to listOf("Sonde O2 vieillie (>100 000 km)","Fuite échappement","Catalyseur dégradé"),
        "P0135" to listOf("Résistance chauffage sonde O2","Câblage chauffage","Sonde O2 défectueuse"),
        "P0171" to listOf("Fuite admission d'air","MAF encrassé","Filtre carburant bouché","Injecteurs encrassés","Pression carburant basse","Sonde O2 défectueuse"),
        "P0172" to listOf("Injecteur qui fuit","Pression carburant trop haute","Sonde O2 défectueuse","Régulateur pression défectueux"),
        "P0174" to listOf("Fuite admission air côté B2","MAF encrassé","Filtre carburant bouché"),
        "P0175" to listOf("Injecteur B2 qui fuit","Pression carburant haute côté B2"),
        "P0201" to listOf("Injecteur cylindre 1 défectueux","Câblage injecteur","Résistance injecteur hors plage"),
        "P0202" to listOf("Injecteur cylindre 2 défectueux","Câblage injecteur"),
        "P0203" to listOf("Injecteur cylindre 3 défectueux","Câblage injecteur"),
        "P0204" to listOf("Injecteur cylindre 4 défectueux","Câblage injecteur"),
        "P0300" to listOf("Bougies usées","Bobines défectueuses","Injecteurs encrassés","Compression faible","Fuite vide","Câblage allumage"),
        "P0301" to listOf("Bougie cylindre 1 usée","Bobine cylindre 1","Injecteur cylindre 1","Fuite compression cyl.1"),
        "P0302" to listOf("Bougie cylindre 2 usée","Bobine cylindre 2","Injecteur cylindre 2","Fuite compression cyl.2"),
        "P0303" to listOf("Bougie cylindre 3 usée","Bobine cylindre 3","Injecteur cylindre 3","Fuite compression cyl.3"),
        "P0304" to listOf("Bougie cylindre 4 usée","Bobine cylindre 4","Injecteur cylindre 4","Fuite compression cyl.4"),
        "P0325" to listOf("Capteur cliquetis défectueux","Câblage capteur cliquetis","Mauvaise qualité carburant"),
        "P0335" to listOf("Capteur vilebrequin CKP défectueux","Câblage CKP","Disque dentelé endommagé"),
        "P0340" to listOf("Capteur arbre cames CMP défectueux","Câblage CMP","Courroie distribution sautée"),
        "P0400" to listOf("Vanne EGR bloquée","Tube EGR bouché","Capteur EGR défectueux"),
        "P0401" to listOf("Vanne EGR encrassée (cokéfaction)","Tube EGR bouché","Capteur débit EGR défectueux"),
        "P0420" to listOf("Catalyseur dégradé (>150 000 km)","Sonde O2 aval défectueuse","Fuite échappement"),
        "P0430" to listOf("Catalyseur B2 dégradé","Sonde O2 aval B2 défectueuse"),
        "P0440" to listOf("Bouchon réservoir mal fermé","Vanne EVAP défectueuse","Fuite circuit vapeurs"),
        "P0442" to listOf("Bouchon réservoir défectueux","Fuite tuyau EVAP","Joint bouchon usé"),
        "P0455" to listOf("Bouchon réservoir ouvert/manquant","Grande fuite circuit EVAP","Vanne EVAP bloquée ouverte"),
        "P0500" to listOf("Capteur VSS défectueux","Câblage VSS","Engrenage capteur de vitesse"),
        "P0505" to listOf("Vanne IAC encrassée","Câblage IAC","Corps papillon encrassé"),
        "P0506" to listOf("Vanne IAC encrassée","Fuite de vide","Corps papillon sale"),
        "P0507" to listOf("Vanne IAC défectueuse","Papillon électronique défaillant"),
        "P0562" to listOf("Alternateur défectueux","Batterie faible","Câblage charge défectueux"),
        "P0606" to listOf("Calculateur ECM/PCM défaillant","Problème alimentation ECM","Mise à la masse ECM"),
        "P0700" to listOf("Module boîte de vitesses","Capteur position sélecteur","Câblage boîte auto"),
        "U0100" to listOf("Bus CAN interrompu","Calculateur moteur hors tension","Câblage CAN défectueux","Fusible calculateur"),
        "U0101" to listOf("Module TCM hors tension","Bus CAN","Câblage TCM"),
        "U0121" to listOf("Module ABS hors tension","Fusible ABS","Bus CAN interrompu"),
        "C0035" to listOf("Capteur ABS roue AV gauche défectueux","Câblage capteur ABS","Roulement roue endommagé"),
        "C0040" to listOf("Capteur ABS défectueux","Câblage ABS","Bague magnétique endommagée"),
        "B0001" to listOf("Capteur impact défectueux","Câblage airbag","Module SRS défaillant")
    )

    // ══════════════════════════════════════════════════════════════════════
    //  BASE DE SYMPTÔMES
    // ══════════════════════════════════════════════════════════════════════
    private val symptomsDb: Map<String, List<String>> = mapOf(
        "P0100" to listOf("Voyant moteur","Ralenti instable","Perte puissance","Surconsommation"),
        "P0101" to listOf("Voyant moteur","Ralenti irrégulier","Consommation élevée"),
        "P0115" to listOf("Voyant moteur","Démarrage difficile à froid","Ralenti riche/pauvre"),
        "P0117" to listOf("Voyant moteur","Richesse mélange faux","Démarrage froid difficile"),
        "P0128" to listOf("Voyant moteur","Chauffe très lente","Consommation accrue","Chauffage habitacle faible"),
        "P0130" to listOf("Voyant moteur","Surconsommation","Mélange air/carburant incorrect"),
        "P0131" to listOf("Voyant moteur","Surconsommation","Puissance réduite"),
        "P0133" to listOf("Voyant moteur","Réponse moteur lente","Surconsommation légère"),
        "P0171" to listOf("Voyant moteur","Ratés possibles","Perte puissance","Démarrage difficile","A-coups"),
        "P0172" to listOf("Voyant moteur","Odeur carburant","Surconsommation","Bougie noire"),
        "P0201" to listOf("Voyant moteur","Raté cylindre 1","Vibration","Perte puissance"),
        "P0300" to listOf("Voyant moteur clignotant","Vibrations intenses","Perte puissance","Odeur soufre","A-coups accélération"),
        "P0301" to listOf("Voyant moteur","Vibration forte","Raté d'allumage cylindre 1"),
        "P0302" to listOf("Voyant moteur","Vibration forte","Raté d'allumage cylindre 2"),
        "P0303" to listOf("Voyant moteur","Vibration forte","Raté d'allumage cylindre 3"),
        "P0304" to listOf("Voyant moteur","Vibration forte","Raté d'allumage cylindre 4"),
        "P0325" to listOf("Voyant moteur","Réduction timing allumage","Perte puissance légère"),
        "P0335" to listOf("Voyant moteur","Démarrage impossible ou difficile","Calage moteur"),
        "P0340" to listOf("Voyant moteur","Démarrage difficile","Calage soudain"),
        "P0401" to listOf("Voyant moteur","A-coups à faible charge","Émissions NOx élevées"),
        "P0420" to listOf("Voyant moteur","Odeur d'œuf pourri","Émissions élevées"),
        "P0440" to listOf("Voyant moteur","Odeur essence","Bouchon réservoir"),
        "P0455" to listOf("Voyant moteur","Forte odeur essence","Bouchon réservoir manquant"),
        "P0562" to listOf("Voyant batterie","Démarrage difficile","Multiples défauts électriques"),
        "P0606" to listOf("Voyant moteur","Refus démarrage","Mode dégradé","Multiples erreurs"),
        "U0100" to listOf("Multiples voyants","Perte communication ECU","Mode dégradé total"),
        "C0035" to listOf("Voyant ABS","ABS non fonctionnel","Voyant freins"),
        "B0001" to listOf("Voyant airbag","Airbags non fonctionnels")
    )

    // ══════════════════════════════════════════════════════════════════════
    //  BASE DE CONSEILS RÉPARATION
    // ══════════════════════════════════════════════════════════════════════
    private val repairDb: Map<String, String> = mapOf(
        "P0100" to "Nettoyer ou remplacer le capteur MAF. Vérifier l'étanchéité du circuit d'admission.",
        "P0101" to "Nettoyer le capteur MAF avec spray dédié. Vérifier les durites d'admission.",
        "P0115" to "Remplacer le capteur ECT (température eau). Vérifier le niveau de liquide.",
        "P0128" to "Remplacer le thermostat. Vérifier si le capteur ECT est correct.",
        "P0130" to "Remplacer la sonde O2 amont (B1S1). Vérifier l'absence de fuite d'échappement.",
        "P0133" to "Remplacer la sonde O2 amont si > 100 000 km. Vérifier fuite d'échappement.",
        "P0171" to "1. Vérifier fuites admission (brumisateur). 2. Nettoyer MAF. 3. Vérifier pression carburant. 4. Remplacer filtre carburant.",
        "P0172" to "Vérifier pression carburant. Contrôler injecteurs (test de débit). Vérifier régulateur pression.",
        "P0201" to "Tester résistance injecteur (11-16 Ω). Si OK, vérifier câblage. Sinon remplacer injecteur.",
        "P0300" to "1. Changer bougies + bobines. 2. Tester compression. 3. Vérifier injecteurs. 4. Contrôler courroie distribution.",
        "P0301" to "Permuter la bougie et la bobine du cylindre 1 avec un autre cylindre. Si le défaut suit → remplacer.",
        "P0302" to "Permuter la bougie et la bobine du cylindre 2. Tester compression cylindre 2.",
        "P0303" to "Permuter la bougie et la bobine du cylindre 3. Tester compression cylindre 3.",
        "P0304" to "Permuter la bougie et la bobine du cylindre 4. Tester compression cylindre 4.",
        "P0325" to "Vérifier câblage capteur cliquetis. Si OK → remplacer capteur. Vérifier qualité carburant.",
        "P0335" to "Vérifier entrefer capteur CKP (0.5-1.5 mm). Contrôler roue dentée. Remplacer capteur si nécessaire.",
        "P0340" to "Vérifier la courroie/chaîne de distribution. Contrôler le capteur CMP et son entrefer.",
        "P0401" to "Nettoyer ou remplacer la vanne EGR. Nettoyer le tube EGR.",
        "P0420" to "Vérifier d'abord la sonde O2 aval. Si OK → catalyseur dégradé à remplacer.",
        "P0440" to "Vérifier bouchon réservoir (joint usé). Tester vanne EVAP. Fumée test circuit vapeurs.",
        "P0455" to "Vérifier bouchon réservoir en premier. Contrôler circuit EVAP complet.",
        "P0562" to "Tester charge batterie et alternateur. Vérifier câblage charge.",
        "P0606" to "Vérifier alimentation et masse du calculateur ECM. En dernier recours : remplacement ECM.",
        "U0100" to "Vérifier les fusibles calculateur moteur. Contrôler câblage CAN (résistances 60 Ω).",
        "C0035" to "Vérifier le capteur ABS de la roue concernée. Contrôler le câblage. Vérifier la bague magnétique sur le moyeu."
    )

    // ══════════════════════════════════════════════════════════════════════
    //  BASE DTC COMPLÈTE (gardée intacte de la version originale)
    // ══════════════════════════════════════════════════════════════════════
    val dtcDb: Map<String, String> = buildMap {
        // P0xxx SAE Standards
        put("P0001","Régulation débit carburant — circuit ouvert")
        put("P0002","Régulation débit carburant — plage/performance")
        put("P0003","Régulation débit carburant — signal bas")
        put("P0004","Régulation débit carburant — signal haut")
        put("P0005","Vanne coupure carburant — circuit ouvert")
        put("P0006","Vanne coupure carburant — signal bas")
        put("P0007","Vanne coupure carburant — signal haut")
        put("P0010","Actionneur phasage arbre cames A — circuit (B1)")
        put("P0011","Arbre cames A — trop avancé / bloqué (B1)")
        put("P0012","Arbre cames A — trop retardé (B1)")
        put("P0013","Actionneur phasage arbre cames B — circuit (B1)")
        put("P0014","Arbre cames B — trop avancé (B1)")
        put("P0015","Arbre cames B — trop retardé (B1)")
        put("P0016","Corrélation vilebrequin/arbre cames A — B1")
        put("P0017","Corrélation vilebrequin/arbre cames B — B1")
        put("P0018","Corrélation vilebrequin/arbre cames A — B2")
        put("P0019","Corrélation vilebrequin/arbre cames B — B2")
        put("P0020","Actionneur phasage arbre cames A — circuit (B2)")
        put("P0021","Arbre cames A — trop avancé (B2)")
        put("P0022","Arbre cames A — trop retardé (B2)")
        put("P0100","Débitmètre MAF — défaut circuit")
        put("P0101","Débitmètre MAF — plage/performance hors limites")
        put("P0102","Débitmètre MAF — signal trop faible")
        put("P0103","Débitmètre MAF — signal trop élevé")
        put("P0104","Débitmètre MAF — circuit intermittent")
        put("P0105","Capteur MAP — défaut circuit")
        put("P0106","Capteur MAP — plage/performance")
        put("P0107","Capteur MAP — signal faible")
        put("P0108","Capteur MAP — signal élevé")
        put("P0110","Capteur IAT température air admission — défaut")
        put("P0111","Capteur IAT — plage/performance")
        put("P0112","Capteur IAT — signal faible")
        put("P0113","Capteur IAT — signal élevé")
        put("P0115","Capteur température liquide ECT — défaut circuit")
        put("P0116","Capteur ECT — plage/performance")
        put("P0117","Capteur ECT — signal faible (court-circuit masse)")
        put("P0118","Capteur ECT — signal élevé (circuit ouvert)")
        put("P0120","Capteur TPS A — défaut circuit")
        put("P0121","Capteur TPS A — plage/performance")
        put("P0122","Capteur TPS A — signal faible")
        put("P0123","Capteur TPS A — signal élevé")
        put("P0125","Température liquide insuffisante (calcul carburant)")
        put("P0128","Thermostat — T° moteur trop basse (ouvert à froid)")
        put("P0130","Sonde O2 — défaut circuit (B1 S1)")
        put("P0131","Sonde O2 — signal trop faible/pauvre (B1 S1)")
        put("P0132","Sonde O2 — signal trop élevé/riche (B1 S1)")
        put("P0133","Sonde O2 — réponse trop lente (B1 S1)")
        put("P0134","Sonde O2 — pas d'activité (B1 S1)")
        put("P0135","Réchauffeur sonde O2 — défaillant (B1 S1)")
        put("P0136","Sonde O2 — défaut circuit (B1 S2)")
        put("P0137","Sonde O2 — signal faible (B1 S2)")
        put("P0138","Sonde O2 — signal élevé (B1 S2)")
        put("P0139","Sonde O2 — réponse lente (B1 S2)")
        put("P0140","Sonde O2 — pas d'activité (B1 S2)")
        put("P0141","Réchauffeur sonde O2 — défaillant (B1 S2)")
        put("P0150","Sonde O2 — défaut circuit (B2 S1)")
        put("P0151","Sonde O2 — signal faible (B2 S1)")
        put("P0152","Sonde O2 — signal élevé (B2 S1)")
        put("P0153","Sonde O2 — réponse lente (B2 S1)")
        put("P0154","Sonde O2 — pas d'activité (B2 S1)")
        put("P0155","Réchauffeur sonde O2 — défaillant (B2 S1)")
        put("P0170","Correction mélange (trim) hors limites — B1")
        put("P0171","Mélange trop pauvre — B1 (fuite air, MAF, pression carburant)")
        put("P0172","Mélange trop riche — B1 (injecteurs fuite, pression carburant)")
        put("P0173","Correction mélange (trim) hors limites — B2")
        put("P0174","Mélange trop pauvre — B2")
        put("P0175","Mélange trop riche — B2")
        put("P0200","Circuit injecteur — défaut général")
        put("P0201","Circuit injecteur cylindre 1 — défaut")
        put("P0202","Circuit injecteur cylindre 2 — défaut")
        put("P0203","Circuit injecteur cylindre 3 — défaut")
        put("P0204","Circuit injecteur cylindre 4 — défaut")
        put("P0205","Circuit injecteur cylindre 5 — défaut")
        put("P0206","Circuit injecteur cylindre 6 — défaut")
        put("P0217","Température moteur trop élevée — surchauffe")
        put("P0219","Régime moteur trop élevé")
        put("P0230","Circuit pompe carburant — défaut")
        put("P0300","Ratés d'allumage aléatoires/multiples (misfire)")
        put("P0301","Raté d'allumage — cylindre 1")
        put("P0302","Raté d'allumage — cylindre 2")
        put("P0303","Raté d'allumage — cylindre 3")
        put("P0304","Raté d'allumage — cylindre 4")
        put("P0305","Raté d'allumage — cylindre 5")
        put("P0306","Raté d'allumage — cylindre 6")
        put("P0307","Raté d'allumage — cylindre 7")
        put("P0308","Raté d'allumage — cylindre 8")
        put("P0316","Ratés allumage au démarrage")
        put("P0325","Capteur cliquetis — défaut circuit (B1)")
        put("P0326","Capteur cliquetis — plage/performance (B1)")
        put("P0327","Capteur cliquetis — signal faible (B1)")
        put("P0328","Capteur cliquetis — signal élevé (B1)")
        put("P0335","Capteur vilebrequin CKP A — défaut circuit")
        put("P0336","Capteur CKP A — plage/performance")
        put("P0337","Capteur CKP A — signal faible")
        put("P0338","Capteur CKP A — signal élevé")
        put("P0340","Capteur arbre cames CMP A — défaut circuit (B1)")
        put("P0341","Capteur CMP A — plage/performance (B1)")
        put("P0342","Capteur CMP A — signal faible (B1)")
        put("P0343","Capteur CMP A — signal élevé (B1)")
        put("P0350","Circuit bobine allumage — défaut général")
        put("P0351","Circuit bobine allumage cyl.1 — défaut")
        put("P0352","Circuit bobine allumage cyl.2 — défaut")
        put("P0353","Circuit bobine allumage cyl.3 — défaut")
        put("P0354","Circuit bobine allumage cyl.4 — défaut")
        put("P0355","Circuit bobine allumage cyl.5 — défaut")
        put("P0356","Circuit bobine allumage cyl.6 — défaut")
        put("P0400","EGR — défaut de flux général")
        put("P0401","EGR — débit insuffisant détecté")
        put("P0402","EGR — débit excessif détecté")
        put("P0403","EGR — circuit actionneur défaillant")
        put("P0420","Efficacité catalyseur sous le seuil — B1")
        put("P0421","Efficacité catalyseur dégradée — B1")
        put("P0430","Efficacité catalyseur sous le seuil — B2")
        put("P0440","EVAP — défaut général système vapeurs carburant")
        put("P0441","EVAP — flux de purge incorrect")
        put("P0442","EVAP — petite fuite détectée")
        put("P0443","EVAP — vanne purge défaillante")
        put("P0446","EVAP — circuit ventilation défaillant")
        put("P0455","EVAP — grande fuite (bouchon réservoir ?)")
        put("P0456","EVAP — très petite fuite détectée")
        put("P0457","EVAP — fuite (bouchon réservoir desserré ?)")
        put("P0500","Capteur vitesse véhicule VSS — défaut circuit")
        put("P0501","Capteur VSS — plage/performance")
        put("P0505","Système contrôle ralenti IAC — défaut")
        put("P0506","Régime ralenti trop bas")
        put("P0507","Régime ralenti trop élevé")
        put("P0520","Capteur pression huile — défaut circuit")
        put("P0524","Pression huile moteur trop basse")
        put("P0560","Tension alimentation système — défaut")
        put("P0562","Tension alimentation trop faible (alternateur ?)")
        put("P0563","Tension alimentation trop élevée")
        put("P0600","Bus communication série — défaut")
        put("P0601","Module ECM — erreur mémoire interne")
        put("P0602","Module ECM — défaut programmation")
        put("P0603","Module ECM — panne mémoire KAM")
        put("P0604","Module ECM — panne RAM interne")
        put("P0605","Module ECM — panne ROM interne")
        put("P0606","Module ECM/PCM — panne processeur")
        put("P0700","Système contrôle transmission — défaut général")
        put("P0705","Capteur position sélecteur TR/PNP — défaut circuit")
        put("P0710","Capteur T° fluide boîte — défaut circuit")
        put("P0715","Capteur vitesse turbine boîte — défaut")
        put("P0720","Capteur vitesse sortie boîte — défaut circuit")
        put("P0730","Rapport démultiplication incorrect")
        put("P0740","Embrayage convertisseur TCC — défaut")
        put("P0741","Embrayage TCC — coincé ouvert")
        // P2xxx
        put("P2004","Volet admission collecteur — coincé ouvert")
        put("P2096","Correction mélange post-catalyseur trop pauvre — B1")
        put("P2097","Correction mélange post-catalyseur trop riche — B1")
        put("P2100","Circuit moteur papillon électronique — circuit ouvert")
        put("P2101","Circuit moteur papillon électronique — plage/performance")
        put("P2111","Papillon électronique — coincé ouvert")
        put("P2112","Papillon électronique — coincé fermé")
        put("P2135","Capteurs TPS A/B — corrélation")
        put("P2187","Système pauvre au ralenti — B1")
        put("P2188","Système riche au ralenti — B1")
        put("P2195","Sonde O2 — signal pauvre bloqué (B1 S1)")
        put("P2196","Sonde O2 — signal riche bloqué (B1 S1)")
        put("P2647","Soupape VVT — défaut circuit A (Honda VTEC)")
        // Renault/Dacia
        put("P1171","Mélange trop pauvre B2 — Renault")
        put("P1232","Pression carburant — trop faible démarrage Renault")
        put("P1487","Valve recyclage vapeurs — Renault")
        put("P1559","Mode dégradé papillon — Renault")
        put("P1600","Alimentation calculateur — Renault")
        // PSA
        put("P1335","Capteur vilebrequin — signal manquant PSA")
        put("P1400","EGR — coupure moteur PSA")
        put("P1560","Calculateur — défaut alimentation 12V PSA")
        // VAG
        put("P1093","Débit carburant insuffisant (pompe HP FSI/TFSI/TDI)")
        put("P1130","Régulation lambda — correction trop pauvre B1 VAG")
        put("P1131","Régulation lambda — correction trop riche B1 VAG")
        put("P1695","Solénoïde turbo N75 — circuit ouvert VAG")
        put("P1699","Pression suralimentation — trop haute VAG")
        // BMW
        put("P1385","VANOS arbre cames admission — fin de course BMW")
        put("P1386","VANOS arbre cames admission — défaut fonctionnel BMW")
        put("P1602","DME/DDE — perte communication EWS (anti-démarrage) BMW")
        // Mercedes
        put("P1050","Pression de suralimentation trop élevée — Mercedes")
        put("P1280","Pression rail carburant — Mercedes CDI")
        // Toyota
        put("P1349","VVT-i — défaut système Toyota")
        put("P1351","Soupape commande VVT-i — Toyota")
        // Honda
        put("P1259","VTEC — pression huile Honda")
        put("P1279","VTEC — circuit solénoïde Honda")
        // Hyundai/Kia
        put("P1693","Solénoïde turbo — Hyundai/Kia")
        // Codes Châssis C0xxx
        put("C0035","Capteur vitesse roue AV gauche — signal bas")
        put("C0036","Capteur vitesse roue AV droite — signal bas")
        put("C0037","Capteur vitesse roue AR gauche — signal bas")
        put("C0038","Capteur vitesse roue AR droite — signal bas")
        put("C0040","Capteur vitesse — plage/performance")
        put("C0050","Capteur angle direction — circuit")
        put("C0110","Moteur pompe ABS — circuit")
        put("C0121","Valve solénoïde isolement ABS — circuit")
        put("C0196","Capteur Yaw rate — circuit")
        put("C0550","Module contrôle électronique — défaut")
        put("C0620","Direction assistée électrique EPS — circuit")
        put("C0650","Frein de stationnement électrique EPB — circuit")
        // Codes Carrosserie B0xxx/B1xxx
        put("B0001","Capteur impact frontal — circuit défaut")
        put("B0013","Airbag conducteur — circuit ouvert")
        put("B0017","Airbag passager — circuit ouvert")
        put("B0021","Airbag latéral gauche — circuit ouvert")
        put("B0023","Airbag latéral droit — circuit ouvert")
        put("B0040","Module airbag SRS — défaut interne")
        put("B1060","Verrouillage centralisé — circuit")
        put("B1100","Groupe éclairage — défaut général")
        put("B1360","Transpondeur clé — circuit")
        put("B1370","Module antivol — défaut")
        // Codes Réseau U0xxx
        put("U0001","Bus CAN haute vitesse — communication")
        put("U0073","Bus CAN — désactivé")
        put("U0100","Communication perdue avec ECM/PCM A")
        put("U0101","Communication perdue avec TCM (boîte de vitesses)")
        put("U0121","Communication perdue avec module ABS/ESP")
        put("U0140","Communication perdue avec module carrosserie BCM")
        put("U0151","Communication perdue avec module SRS/airbags")
        put("U0155","Communication perdue avec tableau de bord")
        put("U0300","Incompatibilité logiciel module interne")
        put("U0401","Données invalides reçues de ECM/PCM")
    }
}