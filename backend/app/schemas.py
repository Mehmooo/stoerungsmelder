"""Datenmodelle für Ein- und Ausgaben, mit serverseitiger Validierung (Pydantic)."""
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

from .config import settings

Prioritaet = Literal["hoch", "mittel", "niedrig"]

KiStatus = Literal["ok", "fallback_ungueltig", "fallback_timeout", "fallback_ausfall"]


class StoerungEingabe(BaseModel):
    """Was die App schickt. Unbekannte Felder und zu lange Texte werden abgelehnt (422)."""
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)

    beschreibung: str = Field(
        min_length=settings.min_eingabe_zeichen,
        max_length=settings.max_eingabe_zeichen,
    )


class KiAntwort(BaseModel):
    """Das einzige erlaubte Format der KI-Antwort.

    - nur genau diese zwei Felder (extra="forbid")
    - prioritaet nur aus der Liste der erlaubten Werte
    - begruendung nicht leer und begrenzt lang
    """
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)

    prioritaet: Prioritaet
    begruendung: str = Field(min_length=1, max_length=settings.max_begruendung_zeichen)


class StoerungAusgabe(BaseModel):
    """Was die App zurückbekommt (gespeicherte Meldung)."""
    id: str
    beschreibung: str
    prioritaet: Prioritaet
    begruendung: str
    ki_status: KiStatus
    erstellt_am: datetime
