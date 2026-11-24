package com.example.myapplication.data

// Eine gespeicherte Störungsmeldung
data class Meldung(
    val id: String,
    val beschreibung: String,
    val prioritaet: String,
    val begruendung: String,
    val zeitpunkt: Long
)

// Der Vorschlag, den die KI zurückgibt
data class KiVorschlag(
    val prioritaet: String,
    val begruendung: String
)
