package com.example.myapplication.data

import android.util.Log
import com.example.myapplication.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Ruft die Gemini API über die OpenAI-kompatible Schnittstelle auf
object GeminiClient {

    private const val API_URL =
        "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
    private const val MODELL = "gemini-flash-lite-latest"

    fun schlagePrioritaetVor(beschreibung: String): KiVorschlag {
        val prompt = """
            Du bist ein Assistent für eine Störungsmelde-App.
            Bewerte die folgende Störung und schlage eine Priorität vor (hoch, mittel oder niedrig).
            Antworte nur mit JSON in diesem Format:
            {"prioritaet": "hoch|mittel|niedrig", "begruendung": "kurze Begründung"}

            Störung: $beschreibung
        """.trimIndent()

        val anfrage = JSONObject()
            .put("model", MODELL)
            .put(
                "messages", JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", prompt)
                )
            )

        val verbindung = URL(API_URL).openConnection() as HttpURLConnection
        verbindung.requestMethod = "POST"
        verbindung.setRequestProperty("Content-Type", "application/json")
        verbindung.setRequestProperty("Authorization", "Bearer ${BuildConfig.GEMINI_API_KEY}")
        verbindung.doOutput = true
        verbindung.outputStream.use { it.write(anfrage.toString().toByteArray()) }

        val statusCode = verbindung.responseCode
        val stream = if (statusCode in 200..299) verbindung.inputStream else verbindung.errorStream
        val antwortText = stream.bufferedReader().use { it.readText() }
        Log.d("GeminiClient", "Anfrage: $anfrage")
        Log.d("GeminiClient", "Antwort: $antwortText")

        if (statusCode !in 200..299) {
            throw RuntimeException("Fehler $statusCode: $antwortText")
        }

        val inhalt = JSONObject(antwortText)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")

        // Manchmal packt das Modell das JSON in ```json ... ```
        val json = JSONObject(inhalt.replace("```json", "").replace("```", "").trim())

        return KiVorschlag(
            prioritaet = json.getString("prioritaet"),
            begruendung = json.getString("begruendung")
        )
    }
}
