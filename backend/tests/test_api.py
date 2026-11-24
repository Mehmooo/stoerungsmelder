"""Tests der API-Endpunkte. Firebase, Firestore und KI werden durch Attrappen ersetzt."""
from datetime import datetime, timezone

import pytest
from fastapi.testclient import TestClient

from app import main
from app.auth import aktuelle_uid
from app.ki import KiErgebnis, fallback


@pytest.fixture
def client(monkeypatch):
    gespeichert: list[dict] = []
    zaehler: dict[str, int] = {}

    def rate_limit(uid: str) -> bool:
        zaehler[uid] = zaehler.get(uid, 0) + 1
        return zaehler[uid] <= 2  # im Test: Limit 2

    def speichern(uid, beschreibung, prioritaet, begruendung, ki_status, t_ein, t_aus):
        eintrag = {
            "id": f"id{len(gespeichert)}", "uid": uid, "beschreibung": beschreibung,
            "prioritaet": prioritaet, "begruendung": begruendung, "ki_status": ki_status,
            "erstellt_am": datetime.now(timezone.utc),
        }
        gespeichert.append(eintrag)
        return eintrag

    def laden(uid):
        return [m for m in gespeichert if m["uid"] == uid]

    async def ki_ok(beschreibung):
        return KiErgebnis("ok", "hoch", "Test-Begründung", 300, 40)

    monkeypatch.setattr(main, "init_firebase", lambda: None)
    monkeypatch.setattr(main.speicher, "pruefe_und_zaehle_rate_limit", rate_limit)
    monkeypatch.setattr(main.speicher, "speichere_meldung", speichern)
    monkeypatch.setattr(main.speicher, "lade_meldungen", laden)
    monkeypatch.setattr(main, "bewerte_stoerung", ki_ok)

    main.app.dependency_overrides[aktuelle_uid] = lambda: "nutzer-a"
    with TestClient(main.app) as c:
        yield c
    main.app.dependency_overrides.clear()


def test_ohne_token_401(client):
    main.app.dependency_overrides.clear()
    antwort = client.post("/stoerung", json={"beschreibung": "Beamer kaputt"})
    assert antwort.status_code == 401


def test_meldung_wird_gespeichert(client):
    antwort = client.post("/stoerung", json={"beschreibung": "Beamer in Raum 110 kaputt"})
    assert antwort.status_code == 201
    daten = antwort.json()
    assert daten["prioritaet"] == "hoch"
    assert daten["ki_status"] == "ok"
    assert "uid" not in daten  # interne Felder gehen nicht an die App


def test_zu_lange_eingabe_422(client):
    antwort = client.post("/stoerung", json={"beschreibung": "a" * 1001})
    assert antwort.status_code == 422
    assert "aaaa" not in antwort.text  # Eingabe wird nicht zurückgespiegelt


def test_zusaetzliche_felder_422(client):
    antwort = client.post("/stoerung", json={"beschreibung": "Beamer kaputt", "prioritaet": "niedrig"})
    assert antwort.status_code == 422


def test_zu_grosser_request_413(client):
    antwort = client.post(
        "/stoerung",
        content=b'{"beschreibung": "' + b"a" * 20_000 + b'"}',
        headers={"Content-Type": "application/json"},
    )
    assert antwort.status_code == 413


def test_rate_limit_429(client):
    for _ in range(2):
        assert client.post("/stoerung", json={"beschreibung": "Beamer kaputt"}).status_code == 201
    antwort = client.post("/stoerung", json={"beschreibung": "Beamer kaputt"})
    assert antwort.status_code == 429


def test_fallback_bei_ki_ausfall(client, monkeypatch):
    async def ki_aus(beschreibung):
        return fallback("fallback_ausfall")

    monkeypatch.setattr(main, "bewerte_stoerung", ki_aus)
    antwort = client.post("/stoerung", json={"beschreibung": "Beamer kaputt"})
    assert antwort.status_code == 201
    assert antwort.json()["ki_status"] == "fallback_ausfall"
    assert antwort.json()["prioritaet"] == "mittel"


def test_nur_eigene_meldungen(client):
    client.post("/stoerung", json={"beschreibung": "Meldung von A"})
    main.app.dependency_overrides[aktuelle_uid] = lambda: "nutzer-b"
    client.post("/stoerung", json={"beschreibung": "Meldung von B"})

    liste_b = client.get("/stoerungen").json()
    assert [m["beschreibung"] for m in liste_b] == ["Meldung von B"]
