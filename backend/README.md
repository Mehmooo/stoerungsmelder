# Störungsmelder – Backend (Variante V2)

FastAPI-Backend zwischen Android-App und KI-Dienst. Läuft als Container auf **Cloud Run in `europe-west3` (Frankfurt)**.

```
App ──(Firebase-ID-Token)──► Backend ──► Vertex AI Gemini (europe-west3, Dienstkonto, kein API-Schlüssel)
                               │
                               └──► Cloud Firestore (europe-west3)
```

## Was das Backend absichert

| Anforderung (Teil C) | Umsetzung | Datei |
|---|---|---|
| Authentifizierung, nur eigene Meldungen | Firebase-ID-Token wird geprüft, alle Abfragen nach `uid` gefiltert, Firestore-Regeln sperren Direktzugriff | `app/auth.py`, `app/speicher.py`, `firestore/firestore.rules` |
| Kein KI-Schlüssel in der App | KI-Aufruf nur im Backend; auf Cloud Run über das Dienstkonto (IAM) | `app/ki.py` |
| Strukturierte, validierte KI-Antwort | JSON-Schema beim Modell + Pydantic-Prüfung (`prioritaet` ∈ {hoch, mittel, niedrig}, `begruendung` 1–300 Zeichen, keine Zusatzfelder) | `app/schemas.py`, `app/ki.py` |
| Verhalten bei Fehlern | ungültige Antwort / Timeout (10 s) / Ausfall → Priorität `mittel` + `ki_status` `fallback_ungueltig` / `fallback_timeout` / `fallback_ausfall` | `app/ki.py` |
| Cloud-Datenbank | Cloud Firestore, Collection `stoerungen` | `app/speicher.py` |
| Kostenschutz | Eingabe 5–1000 Zeichen, Request max. 16 KB, `max_output_tokens = 200`, 20 Meldungen pro Person und Tag | `app/config.py`, `app/main.py` |
| Datenschutz im Betrieb | Störungstexte werden nicht geloggt, nur uid, Status und Tokenzahlen | `app/main.py`, `app/ki.py` |

## Lokal starten

```powershell
cd backend
py -3.11 -m venv .venv
.\.venv\Scripts\pip install -r requirements-dev.txt
copy .env.example .env        # Werte eintragen
gcloud auth application-default login   # für Firestore/Firebase/Vertex lokal
.\.venv\Scripts\uvicorn app.main:app --reload --port 8080
```

Der Emulator erreicht den PC unter `http://10.0.2.2:8080`.

Tests (ohne Internet, alles gemockt):

```powershell
.\.venv\Scripts\python -m pytest
```

## Einmalige Einrichtung in der Cloud

1. **Firebase-Projekt** anlegen (console.firebase.google.com) → dadurch entsteht auch ein Google-Cloud-Projekt.
2. **Authentication** → *Sign-in method* → **E-Mail/Passwort** aktivieren.
3. **Firestore Database** → *Datenbank erstellen* → Standort **`europe-west3 (Frankfurt)`**, Produktionsmodus.
4. **Firestore-Regeln** aus `firestore/firestore.rules` im Tab *Regeln* einfügen und veröffentlichen.
5. **Index**: wird beim ersten Aufruf von `GET /stoerungen` per Link in der Fehlermeldung angeboten, oder mit `firestore/firestore.indexes.json` anlegen.
6. **Abrechnung** aktivieren (Blaze/Pay-as-you-go, für Cloud Run und Vertex AI nötig) und **Budget-Alarm** setzen
   (Cloud Console → *Abrechnung* → *Budgets & Benachrichtigungen*, z. B. 5 €).
7. **Vertex AI API** und **Cloud Run API** aktivieren.
8. **Dienstkonto** `stoerungsmelder-backend` anlegen mit den Rollen
   *Cloud Datastore-Nutzer* (`roles/datastore.user`) und *Vertex AI-Nutzer* (`roles/aiplatform.user`). Keinen Schlüssel herunterladen.
9. Prüfen, ob `KI_MODELL` in `europe-west3` verfügbar ist (Vertex AI → Model Garden). Sonst ein dort verfügbares Gemini-Modell eintragen.

## Deployment auf Cloud Run

Am einfachsten über die **Cloud Shell** im Browser (dort ist `gcloud` schon installiert), nachdem das Repo geklont wurde:

```bash
gcloud run deploy stoerungsmelder-backend \
  --source backend \
  --region europe-west3 \
  --service-account stoerungsmelder-backend@PROJEKT_ID.iam.gserviceaccount.com \
  --set-env-vars GOOGLE_CLOUD_PROJECT=PROJEKT_ID,KI_ANBIETER=vertex,VERTEX_REGION=europe-west3,KI_MODELL=gemini-3.5-flash \
  --max-instances 2 \
  --allow-unauthenticated
```

`--allow-unauthenticated` heißt nur, dass Cloud Run die Anfrage durchlässt; jeder fachliche Endpunkt verlangt trotzdem ein gültiges Firebase-ID-Token. `--max-instances 2` begrenzt zusätzlich die Kosten.

Die ausgegebene URL (`https://...run.app`) kommt in der App in `local.properties` als `BACKEND_URL=...`.

## Evaluation der KI-Antworten (Teil D)

`evaluation/testset.json` enthält 18 Fälle mit erwarteter Priorität: 9 normale Fälle, 5 Grenzfälle
(unverständlich, Englisch, keine Störung, sehr lang, zu lang) und 4 Prompt-Injection-Versuche.
Das Skript schickt jeden Fall durch dieselbe Kette wie `POST /stoerung` (Eingabeprüfung → KI → Validierung → Fallback),
aber ohne Anmeldung, Rate Limit und Firestore.

```powershell
cd backend
.\.venv\Scripts\python -m evaluation.evaluiere --wiederholungen 3 --preis-eingabe 1.50 --preis-ausgabe 9.00
```

Ergebnis: `evaluation/ergebnisse/laeufe_<zeit>.csv` (jeder Lauf einzeln, inkl. Rohantwort der KI) und
`zusammenfassung_<zeit>.md` (gültige JSON-Antworten, Übereinstimmung, Konsistenz, Tokens, Monatskosten).
Die Preise bitte vorher mit der aktuellen Vertex-AI-Preisliste abgleichen.
