package com.example.myapplication.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// Speichert die Meldungen lokal auf dem Gerät (SharedPreferences, als JSON-Text)
class MeldungSpeicher(context: Context) {

    private val prefs = context.getSharedPreferences("meldungen", Context.MODE_PRIVATE)

    fun laden(): List<Meldung> {
        val text = prefs.getString("liste", "[]") ?: "[]"
        val array = JSONArray(text)
        val ergebnis = mutableListOf<Meldung>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            ergebnis.add(
                Meldung(
                    id = obj.getString("id"),
                    beschreibung = obj.getString("beschreibung"),
                    prioritaet = obj.getString("prioritaet"),
                    begruendung = obj.getString("begruendung"),
                    zeitpunkt = obj.getLong("zeitpunkt")
                )
            )
        }
        return ergebnis
    }

    fun speichern(meldungen: List<Meldung>) {
        val array = JSONArray()
        for (m in meldungen) {
            array.put(
                JSONObject()
                    .put("id", m.id)
                    .put("beschreibung", m.beschreibung)
                    .put("prioritaet", m.prioritaet)
                    .put("begruendung", m.begruendung)
                    .put("zeitpunkt", m.zeitpunkt)
            )
        }
        prefs.edit().putString("liste", array.toString()).apply()
    }
}
