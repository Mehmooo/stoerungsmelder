package com.example.myapplication.data

// Grenzen der Eingabe – müssen zu den Werten im Backend passen (backend/app/config.py).
// Das Backend prüft sie ein zweites Mal, die App ist nur die erste Hürde.
const val MIN_BESCHREIBUNG_ZEICHEN = 5
const val MAX_BESCHREIBUNG_ZEICHEN = 1000

// Eine Störungsmeldung, so wie das Backend sie zurückgibt
data class Meldung(
    val id: String,
    val beschreibung: String,
    val prioritaet: String,
    val begruendung: String,
    // "ok" = Bewertung durch die KI, "fallback_..." = KI nicht verfügbar, vorläufige Priorität
    val kiStatus: String,
    val erstelltAm: Long
) {
    val istKiBewertung: Boolean get() = kiStatus == "ok"
}
