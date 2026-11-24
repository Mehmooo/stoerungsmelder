"""Speicherung in Cloud Firestore (Region europe-west3) und Rate Limit pro Person.

Collection "stoerungen": eine Meldung pro Dokument, mit der uid der meldenden Person.
Collection "rate_limits": ein Zähler pro Person und Tag (Dokument-ID "<uid>_<YYYY-MM-DD>").

Die App greift NICHT direkt auf Firestore zu, sondern nur über dieses Backend
(siehe firestore/firestore.rules: alle direkten Client-Zugriffe sind gesperrt).
"""
from datetime import datetime, timedelta, timezone

from firebase_admin import firestore as admin_firestore
from google.cloud import firestore
from google.cloud.firestore_v1.base_query import FieldFilter

from .config import settings

STOERUNGEN = "stoerungen"
RATE_LIMITS = "rate_limits"


def _db() -> firestore.Client:
    return admin_firestore.client()


def pruefe_und_zaehle_rate_limit(uid: str) -> bool:
    """Erhöht den Tageszähler der Person atomar (Transaktion).

    Gibt False zurück, wenn das Tageslimit schon erreicht ist (dann wird nicht gezählt).
    Gezählt wird VOR dem KI-Aufruf, weil schon der Aufruf Kosten verursachen kann.
    """
    jetzt = datetime.now(timezone.utc)
    heute = jetzt.date().isoformat()
    db = _db()
    ref = db.collection(RATE_LIMITS).document(f"{uid}_{heute}")

    @firestore.transactional
    def _in_transaktion(transaktion: firestore.Transaction) -> bool:
        snapshot = ref.get(transaction=transaktion)
        anzahl = snapshot.get("anzahl") if snapshot.exists else 0
        if anzahl >= settings.rate_limit_pro_tag:
            return False
        transaktion.set(ref, {
            "uid": uid,
            "datum": heute,
            "anzahl": anzahl + 1,
            # Für eine TTL-Richtlinie in Firestore: alte Zähler werden automatisch gelöscht
            "ablauf": jetzt + timedelta(days=2),
        })
        return True

    return _in_transaktion(db.transaction())


def speichere_meldung(
    uid: str,
    beschreibung: str,
    prioritaet: str,
    begruendung: str,
    ki_status: str,
    tokens_eingabe: int | None,
    tokens_ausgabe: int | None,
) -> dict:
    ref = _db().collection(STOERUNGEN).document()
    daten = {
        "uid": uid,
        "beschreibung": beschreibung,
        "prioritaet": prioritaet,
        "begruendung": begruendung,
        "ki_status": ki_status,
        "ki_modell": settings.ki_modell,
        "ki_tokens_eingabe": tokens_eingabe,
        "ki_tokens_ausgabe": tokens_ausgabe,
        "erstellt_am": datetime.now(timezone.utc),
    }
    ref.set(daten)
    return {"id": ref.id, **daten}


def lade_meldungen(uid: str, limit: int = 100) -> list[dict]:
    """Nur die Meldungen der angemeldeten Person (uid kommt aus dem geprüften Token)."""
    abfrage = (
        _db().collection(STOERUNGEN)
        .where(filter=FieldFilter("uid", "==", uid))
        .order_by("erstellt_am", direction=firestore.Query.DESCENDING)
        .limit(limit)
    )
    return [{"id": doc.id, **doc.to_dict()} for doc in abfrage.stream()]
