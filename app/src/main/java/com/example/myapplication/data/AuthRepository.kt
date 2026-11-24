package com.example.myapplication.data

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await

// Anmeldung über Firebase Authentication (E-Mail + Passwort).
// Das Passwort geht nur an Firebase, nie an unser Backend.
class AuthRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance()) {

    val istAngemeldet: Boolean get() = auth.currentUser != null
    val email: String? get() = auth.currentUser?.email

    suspend fun anmelden(email: String, passwort: String) {
        auth.signInWithEmailAndPassword(email, passwort).await()
    }

    suspend fun registrieren(email: String, passwort: String) {
        auth.createUserWithEmailAndPassword(email, passwort).await()
    }

    fun abmelden() {
        auth.signOut()
    }

    // Kurzlebiges ID-Token (ca. 1 Stunde gültig). Firebase erneuert es bei Bedarf automatisch.
    // Das Backend prüft dieses Token und erkennt daran, wer die Anfrage stellt.
    suspend fun idToken(): String {
        val nutzer = auth.currentUser
            ?: throw BackendFehler("Bitte melde dich zuerst an.", abgemeldet = true)
        return nutzer.getIdToken(false).await().token
            ?: throw BackendFehler("Anmeldung fehlgeschlagen. Bitte erneut anmelden.", abgemeldet = true)
    }
}
