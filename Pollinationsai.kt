package com.example.dz_diag

// ═══════════════════════════════════════════════════════════════════════════
//  PollinationsAI.kt — Intégration Pollinations AI Text API
//
//  Pollinations AI fournit un accès GRATUIT et SANS CLÉ API à des modèles
//  de langage (basé sur OpenAI) via une API HTTP simple.
//
//  Endpoint utilisé :
//    GET https://text.pollinations.ai/{prompt_encodé}
//    ou
//    POST https://text.pollinations.ai/
//         Body: { "messages": [...], "model": "openai", "seed": 42 }
//
//  On utilise POST pour contrôler le prompt système et avoir des réponses
//  structurées JSON que l'app parse facilement.
//
//  Format de réponse demandé (JSON strict) :
//  {
//    "signification": "...",
//    "systeme": "...",
//    "urgence": "CRITIQUE|URGENT|MODÉRÉ|INFO",
//    "peut_rouler": "...",
//    "causes": ["...", "...", "..."],
//    "symptomes": ["...", "...", "..."],
//    "verifications": ["...", "...", "..."],
//    "conseil": "..."
//  }
// ═══════════════════════════════════════════════════════════════════════════

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class DtcAiAnalysis(
    val signification: String = "",
    val systeme:       String = "",
    val urgence:       String = "",
    val peutRouler:    String = "",
    val causes:        List<String> = emptyList(),
    val symptomes:     List<String> = emptyList(),
    val verifications: List<String> = emptyList(),
    val conseil:       String = ""
)

object PollinationsAI {

    private const val API_URL = "https://text.pollinations.ai/"

    // ── Analyse complète d'un code DTC ───────────────────────────────────
    suspend fun analyzeDtc(
        code: String,
        description: String = "",
        vehicleContext: String = ""
    ): Result<DtcAiAnalysis> = withContext(Dispatchers.IO) {

        try {
            val systemPrompt = """
Tu es un expert en diagnostic automobile OBD-II. 
Réponds UNIQUEMENT en JSON valide, sans texte avant ni après, sans blocs markdown.
Format exact requis :
{
  "signification": "explication claire du code en français",
  "systeme": "système automobile concerné (ex: Moteur / Allumage / Carburant / ABS / etc.)",
  "urgence": "CRITIQUE ou URGENT ou MODÉRÉ ou INFO",
  "peut_rouler": "conseil court sur si le conducteur peut continuer à rouler",
  "causes": ["cause 1", "cause 2", "cause 3", "cause 4"],
  "symptomes": ["symptôme 1", "symptôme 2", "symptôme 3"],
  "verifications": ["1. première vérification à faire", "2. deuxième vérification", "3. troisième vérification", "4. quatrième vérification"],
  "conseil": "conseil de réparation pratique en 2-3 phrases"
}
""".trimIndent()

            val userPrompt = buildString {
                append("Analyse ce code défaut OBD-II : $code")
                if (description.isNotBlank()) append("\nDescription connue : $description")
                if (vehicleContext.isNotBlank()) append("\nContexte véhicule : $vehicleContext")
                append("\n\nDonne une analyse complète en JSON.")
            }

            val requestBody = JSONObject().apply {
                put("model", "openai")
                put("seed", code.hashCode().and(0x7FFFFFFF) % 1000)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                })
            }

            val url = URL(API_URL)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 15_000
            conn.readTimeout    = 30_000
            conn.doOutput       = true

            conn.outputStream.use { os ->
                os.write(requestBody.toString().toByteArray(Charsets.UTF_8))
                os.flush()
            }

            val responseCode = conn.responseCode
            val stream = if (responseCode in 200..299) conn.inputStream else conn.errorStream

            val rawResponse = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                .use { it.readText() }

            conn.disconnect()

            if (responseCode !in 200..299) {
                return@withContext Result.failure(
                    Exception("API Pollinations erreur $responseCode : ${rawResponse.take(200)}")
                )
            }

            // Parser la réponse JSON
            val analysis = parseAiResponse(rawResponse)
            Result.success(analysis)

        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── Parser la réponse ─────────────────────────────────────────────────
    private fun parseAiResponse(raw: String): DtcAiAnalysis {
        // Nettoyer la réponse : supprimer blocs markdown si présents
        val cleaned = raw
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("```\\s*"), "")
            .trim()

        // Trouver le bloc JSON (entre { et })
        val jsonStart = cleaned.indexOf('{')
        val jsonEnd   = cleaned.lastIndexOf('}')

        if (jsonStart < 0 || jsonEnd <= jsonStart) {
            // Pas de JSON → retourner un résultat basique avec le texte brut
            return DtcAiAnalysis(
                signification = cleaned.take(300),
                conseil       = "Réponse IA non structurée — voir texte ci-dessus"
            )
        }

        return try {
            val json = JSONObject(cleaned.substring(jsonStart, jsonEnd + 1))

            fun jsonArray(key: String): List<String> {
                val arr = json.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).map { arr.optString(it, "") }.filter { it.isNotBlank() }
            }

            DtcAiAnalysis(
                signification = json.optString("signification", ""),
                systeme       = json.optString("systeme", ""),
                urgence       = json.optString("urgence", ""),
                peutRouler    = json.optString("peut_rouler", ""),
                causes        = jsonArray("causes"),
                symptomes     = jsonArray("symptomes"),
                verifications = jsonArray("verifications"),
                conseil       = json.optString("conseil", "")
            )
        } catch (e: Exception) {
            DtcAiAnalysis(
                signification = "Erreur parsing réponse IA : ${e.message}",
                conseil       = cleaned.take(400)
            )
        }
    }
}