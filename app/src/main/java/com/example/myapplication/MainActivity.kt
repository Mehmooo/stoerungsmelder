package com.example.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.GeminiClient
import com.example.myapplication.data.KiVorschlag
import com.example.myapplication.data.Meldung
import com.example.myapplication.data.MeldungSpeicher
import com.example.myapplication.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    StoerungsmeldeScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
fun StoerungsmeldeScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val speicher = remember { MeldungSpeicher(context) }
    val meldungen = remember { mutableStateListOf<Meldung>().apply { addAll(speicher.laden()) } }

    var beschreibung by remember { mutableStateOf("") }
    var vorschlag by remember { mutableStateOf<KiVorschlag?>(null) }
    var laedt by remember { mutableStateOf(false) }
    var fehler by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Störung melden", style = MaterialTheme.typography.headlineSmall)
        }

        item {
            OutlinedTextField(
                value = beschreibung,
                onValueChange = {
                    beschreibung = it
                    vorschlag = null
                },
                label = { Text("Beschreibung der Störung") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
        }

        item {
            Button(
                onClick = {
                    laedt = true
                    fehler = null
                    vorschlag = null
                    scope.launch {
                        try {
                            vorschlag = withContext(Dispatchers.IO) {
                                GeminiClient.schlagePrioritaetVor(beschreibung)
                            }
                        } catch (e: Exception) {
                            fehler = e.message
                        } finally {
                            laedt = false
                        }
                    }
                },
                enabled = beschreibung.isNotBlank() && !laedt,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Priorität vorschlagen")
            }
        }

        if (laedt) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        fehler?.let { fehlerText ->
            item {
                Text("Fehler: $fehlerText", color = MaterialTheme.colorScheme.error)
            }
        }

        vorschlag?.let { aktuellerVorschlag ->
            item {
                VorschlagKarte(
                    vorschlag = aktuellerVorschlag,
                    onSpeichern = {
                        val neueMeldung = Meldung(
                            id = UUID.randomUUID().toString(),
                            beschreibung = beschreibung,
                            prioritaet = aktuellerVorschlag.prioritaet,
                            begruendung = aktuellerVorschlag.begruendung,
                            zeitpunkt = System.currentTimeMillis()
                        )
                        meldungen.add(0, neueMeldung)
                        speicher.speichern(meldungen)
                        beschreibung = ""
                        vorschlag = null
                    }
                )
            }
        }

        item {
            Spacer(modifier = Modifier.padding(4.dp))
            Text(
                "Meine Meldungen (${meldungen.size})",
                style = MaterialTheme.typography.titleMedium
            )
        }

        items(meldungen, key = { it.id }) { meldung ->
            MeldungKarte(meldung)
        }
    }
}

@Composable
fun VorschlagKarte(vorschlag: KiVorschlag, onSpeichern: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("KI-Vorschlag", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.padding(4.dp))
            PrioritaetText(vorschlag.prioritaet)
            Text(vorschlag.begruendung)
            Spacer(modifier = Modifier.padding(4.dp))
            Button(onClick = onSpeichern) {
                Text("Meldung speichern")
            }
        }
    }
}

@Composable
fun MeldungKarte(meldung: Meldung) {
    val datum = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(meldung.zeitpunkt))
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row {
                PrioritaetText(meldung.prioritaet)
                Spacer(modifier = Modifier.width(8.dp))
                Text(datum, style = MaterialTheme.typography.bodySmall)
            }
            Text(meldung.beschreibung, fontWeight = FontWeight.Medium)
            Text(meldung.begruendung, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun PrioritaetText(prioritaet: String) {
    val farbe = when (prioritaet.lowercase()) {
        "hoch" -> Color(0xFFC62828)
        "mittel" -> Color(0xFFEF6C00)
        "niedrig" -> Color(0xFF2E7D32)
        else -> Color.Gray
    }
    Text(
        text = "Priorität: $prioritaet",
        color = farbe,
        fontWeight = FontWeight.Bold
    )
}

@Preview(showBackground = true)
@Composable
fun StoerungsmeldeScreenPreview() {
    MyApplicationTheme {
        StoerungsmeldeScreen()
    }
}
