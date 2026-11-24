package com.example.myapplication.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.MAX_BESCHREIBUNG_ZEICHEN
import com.example.myapplication.data.MIN_BESCHREIBUNG_ZEICHEN
import com.example.myapplication.data.Meldung
import com.example.myapplication.ui.theme.MyApplicationTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StoerungScreen(
    zustand: StoerungUiZustand,
    onMelden: (beschreibung: String, beiErfolg: () -> Unit) -> Unit,
    onAktualisieren: () -> Unit,
    onAbmelden: () -> Unit,
    modifier: Modifier = Modifier
) {
    // rememberSaveable: der Text bleibt auch beim Drehen des Geräts erhalten
    var beschreibung by rememberSaveable { mutableStateOf("") }
    val laengeOk = beschreibung.trim().length >= MIN_BESCHREIBUNG_ZEICHEN

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Störung melden", style = MaterialTheme.typography.headlineSmall)
                    zustand.email?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                TextButton(onClick = onAbmelden) { Text("Abmelden") }
            }
        }

        item {
            OutlinedTextField(
                value = beschreibung,
                // Eingabe wird schon in der App auf die Höchstlänge begrenzt
                onValueChange = { if (it.length <= MAX_BESCHREIBUNG_ZEICHEN) beschreibung = it },
                label = { Text("Beschreibung der Störung") },
                supportingText = {
                    Text("${beschreibung.length} / $MAX_BESCHREIBUNG_ZEICHEN Zeichen")
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
        }

        item {
            // Transparenz- und Datenschutzhinweis
            Text(
                "Bitte keine Namen oder andere personenbezogenen Daten eingeben. " +
                    "Die Beschreibung wird zur Bewertung an einen KI-Dienst (Google Gemini, " +
                    "Verarbeitung in der EU) übermittelt. Die Priorität ist ein KI-Vorschlag.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        item {
            Button(
                onClick = { onMelden(beschreibung) { beschreibung = "" } },
                enabled = laengeOk && !zustand.sendet,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Störung melden")
            }
        }

        if (zustand.sendet) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        zustand.fehler?.let { fehlerText ->
            item { Text(fehlerText, color = MaterialTheme.colorScheme.error) }
        }

        zustand.letzteMeldung?.let { meldung ->
            item { ErgebnisKarte(meldung) }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Meine Meldungen (${zustand.meldungen.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onAktualisieren, enabled = !zustand.laedtListe) {
                    Text("Aktualisieren")
                }
            }
        }

        if (zustand.laedtListe) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        items(zustand.meldungen, key = { it.id }) { meldung ->
            MeldungKarte(meldung)
        }
    }
}

@Composable
private fun ErgebnisKarte(meldung: Meldung) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                if (meldung.istKiBewertung) "Gespeichert – KI-Vorschlag" else "Gespeichert – ohne KI-Bewertung",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.padding(4.dp))
            PrioritaetText(meldung.prioritaet)
            Text(meldung.begruendung)
        }
    }
}

@Composable
private fun MeldungKarte(meldung: Meldung) {
    val datum = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(meldung.erstelltAm))
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrioritaetText(meldung.prioritaet)
                Spacer(modifier = Modifier.width(8.dp))
                Text(datum, style = MaterialTheme.typography.bodySmall)
            }
            Text(meldung.beschreibung, fontWeight = FontWeight.Medium)
            Text(
                (if (meldung.istKiBewertung) "KI-Vorschlag: " else "Vorläufig: ") + meldung.begruendung,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun PrioritaetText(prioritaet: String) {
    val farbe = when (prioritaet) {
        "hoch" -> Color(0xFFC62828)
        "mittel" -> Color(0xFFEF6C00)
        "niedrig" -> Color(0xFF2E7D32)
        else -> Color.Gray
    }
    Text(text = "Priorität: $prioritaet", color = farbe, fontWeight = FontWeight.Bold)
}

@Preview(showBackground = true)
@Composable
private fun StoerungScreenPreview() {
    val beispiel = Meldung(
        id = "1",
        beschreibung = "Beamer in Hörsaal 110 ausgefallen",
        prioritaet = "hoch",
        begruendung = "Die Vorlesung kann nicht stattfinden.",
        kiStatus = "ok",
        erstelltAm = System.currentTimeMillis()
    )
    MyApplicationTheme {
        StoerungScreen(
            zustand = StoerungUiZustand(
                angemeldet = true,
                email = "test@example.com",
                meldungen = listOf(beispiel),
                letzteMeldung = beispiel
            ),
            onMelden = { _, _ -> },
            onAktualisieren = {},
            onAbmelden = {}
        )
    }
}
