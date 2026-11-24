package com.example.myapplication.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.AuthRepository
import com.example.myapplication.data.BackendClient
import com.example.myapplication.data.BackendFehler
import com.example.myapplication.data.Meldung
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Alles, was der Bildschirm anzeigen muss, an einer Stelle
data class StoerungUiZustand(
    val angemeldet: Boolean = false,
    val email: String? = null,
    val authLaeuft: Boolean = false,
    val meldungen: List<Meldung> = emptyList(),
    val laedtListe: Boolean = false,
    val sendet: Boolean = false,
    val letzteMeldung: Meldung? = null,
    val fehler: String? = null
)

// Das ViewModel hält den Zustand auch beim Drehen des Bildschirms und
// trennt die Logik (Anmeldung, Backend) von der Oberfläche.
class StoerungViewModel(
    private val auth: AuthRepository = AuthRepository(),
    private val backend: BackendClient = BackendClient(auth)
) : ViewModel() {

    private val _zustand = MutableStateFlow(
        StoerungUiZustand(angemeldet = auth.istAngemeldet, email = auth.email)
    )
    val zustand: StateFlow<StoerungUiZustand> = _zustand.asStateFlow()

    init {
        if (auth.istAngemeldet) ladeMeldungen()
    }

    fun anmelden(email: String, passwort: String) = authAktion { auth.anmelden(email.trim(), passwort) }

    fun registrieren(email: String, passwort: String) = authAktion { auth.registrieren(email.trim(), passwort) }

    fun abmelden() {
        auth.abmelden()
        _zustand.value = StoerungUiZustand()
    }

    fun ladeMeldungen() {
        _zustand.update { it.copy(laedtListe = true, fehler = null) }
        viewModelScope.launch {
            try {
                val liste = backend.ladeMeldungen()
                _zustand.update { it.copy(meldungen = liste) }
            } catch (e: BackendFehler) {
                behandle(e)
            } finally {
                _zustand.update { it.copy(laedtListe = false) }
            }
        }
    }

    fun melden(beschreibung: String, beiErfolg: () -> Unit) {
        _zustand.update { it.copy(sendet = true, fehler = null, letzteMeldung = null) }
        viewModelScope.launch {
            try {
                val meldung = backend.meldeStoerung(beschreibung.trim())
                _zustand.update { it.copy(letzteMeldung = meldung, meldungen = listOf(meldung) + it.meldungen) }
                beiErfolg()
            } catch (e: BackendFehler) {
                behandle(e)
            } finally {
                _zustand.update { it.copy(sendet = false) }
            }
        }
    }

    private fun authAktion(aktion: suspend () -> Unit) {
        _zustand.update { it.copy(authLaeuft = true, fehler = null) }
        viewModelScope.launch {
            try {
                aktion()
                _zustand.update { it.copy(angemeldet = true, email = auth.email, authLaeuft = false) }
                ladeMeldungen()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _zustand.update { it.copy(authLaeuft = false, fehler = authFehlertext(e)) }
            }
        }
    }

    private fun behandle(e: BackendFehler) {
        if (e.abgemeldet) {
            auth.abmelden()
            _zustand.value = StoerungUiZustand(fehler = e.nutzerText)
        } else {
            _zustand.update { it.copy(fehler = e.nutzerText) }
        }
    }

    private fun authFehlertext(e: Exception): String = when (e) {
        is FirebaseAuthWeakPasswordException -> "Das Passwort ist zu schwach (mindestens 6 Zeichen)."
        is FirebaseAuthUserCollisionException -> "Für diese E-Mail-Adresse gibt es schon ein Konto."
        is FirebaseAuthInvalidUserException,
        is FirebaseAuthInvalidCredentialsException -> "E-Mail oder Passwort ist falsch."
        is FirebaseNetworkException -> "Keine Internetverbindung."
        else -> "Anmeldung fehlgeschlagen. Bitte erneut versuchen."
    }
}
