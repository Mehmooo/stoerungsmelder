package com.example.myapplication.data

import com.example.myapplication.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// Fehler mit einem Text, der direkt in der App angezeigt werden kann
class BackendFehler(
    val nutzerText: String,
    val abgemeldet: Boolean = false
) : Exception(nutzerText)

// Spricht mit dem eigenen Backend. Die App kennt den KI-Dienst nicht und hat keinen Schlüssel dafür.
class BackendClient(
    private val auth: AuthRepository,
    private val baseUrl: String = BuildConfig.BACKEND_URL
) {

    suspend fun meldeStoerung(beschreibung: String): Meldung {
        val body = JSONObject().put("beschreibung", beschreibung).toString()
        val antwort = anfrage("POST", "/stoerung", body)
        return meldungAusJson(JSONObject(antwort))
    }

    suspend fun ladeMeldungen(): List<Meldung> {
        val array = JSONArray(anfrage("GET", "/stoerungen", null))
        return (0 until array.length()).map { meldungAusJson(array.getJSONObject(it)) }
    }

    private suspend fun anfrage(methode: String, pfad: String, body: String?): String {
        val token = auth.idToken()
        return withContext(Dispatchers.IO) {
            val verbindung = URL(baseUrl + pfad).openConnection() as HttpURLConnection
            try {
                // Feste Zeitlimits: die App wartet nie endlos
                verbindung.connectTimeout = 10_000
                verbindung.readTimeout = 20_000
                verbindung.requestMethod = methode
                verbindung.setRequestProperty("Authorization", "Bearer $token")
                verbindung.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    verbindung.doOutput = true
                    verbindung.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    verbindung.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }

                val statusCode = verbindung.responseCode
                val stream = if (statusCode in 200..299) verbindung.inputStream else verbindung.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

                if (statusCode !in 200..299) {
                    throw fehlerFuer(statusCode, text)
                }
                text
            } catch (e: SocketTimeoutException) {
                throw BackendFehler("Der Server antwortet nicht. Bitte später erneut versuchen.")
            } catch (e: IOException) {
                throw BackendFehler("Keine Verbindung zum Server. Bitte Internetverbindung prüfen.")
            } finally {
                verbindung.disconnect()
            }
        }
    }

    // Übersetzt HTTP-Statuscodes in verständliche Meldungen (keine technischen Details anzeigen)
    private fun fehlerFuer(statusCode: Int, text: String): BackendFehler {
        val detail = runCatching { JSONObject(text).optString("detail") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        return when (statusCode) {
            401 -> BackendFehler("Deine Anmeldung ist abgelaufen. Bitte melde dich erneut an.", abgemeldet = true)
            413, 422 -> BackendFehler(detail ?: "Die Eingabe ist ungültig.")
            429 -> BackendFehler(detail ?: "Zu viele Meldungen. Bitte später erneut versuchen.")
            else -> BackendFehler("Serverfehler ($statusCode). Bitte später erneut versuchen.")
        }
    }

    private fun meldungAusJson(json: JSONObject) = Meldung(
        id = json.getString("id"),
        beschreibung = json.getString("beschreibung"),
        prioritaet = json.getString("prioritaet"),
        begruendung = json.getString("begruendung"),
        kiStatus = json.getString("ki_status"),
        erstelltAm = zeitAusIso(json.getString("erstellt_am"))
    )

    // Das Backend liefert die Zeit in UTC, z. B. "2026-11-24T14:05:31.123Z"
    private fun zeitAusIso(text: String): Long {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return runCatching { format.parse(text.take(19))?.time }.getOrNull() ?: 0L
    }
}
