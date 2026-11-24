"""Zentrale Konfiguration des Backends.

Alle Werte kommen aus Umgebungsvariablen (auf Cloud Run) oder aus einer lokalen
.env-Datei (nur Entwicklung, steht in .gitignore). Im Code steht kein Geheimnis.
"""
from typing import Literal

from pydantic import SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    # Google-Cloud-/Firebase-Projekt (Firestore, Firebase Auth und Vertex AI)
    google_cloud_project: str | None = None

    # KI-Anbieter: "vertex" = Vertex AI in der EU über das Dienstkonto (ohne API-Schlüssel, Produktion)
    #              "gemini_api" = Gemini API mit Schlüssel aus GEMINI_API_KEY (nur lokale Entwicklung)
    ki_anbieter: Literal["vertex", "gemini_api"] = "vertex"
    vertex_region: str = "europe-west3"
    gemini_api_key: SecretStr | None = None
    # Feste Modellversion statt "-latest"-Alias -> reproduzierbare Ergebnisse (Teil D)
    ki_modell: str = "gemini-3.1-flash-lite"

    # Grenzen gegen Kostenexplosion und Missbrauch
    max_eingabe_zeichen: int = 1000
    min_eingabe_zeichen: int = 5
    max_request_bytes: int = 16_000
    max_ausgabe_tokens: int = 200
    max_begruendung_zeichen: int = 300
    ki_timeout_sekunden: float = 10.0
    rate_limit_pro_tag: int = 20
    # Denk-Budget des Modells. 0 = aus (sonst verbrauchen "Gedanken" das Ausgabe-Limit).
    # Leer lassen (KI_THINKING_BUDGET=) bei Modellen, die das Abschalten nicht unterstützen.
    ki_thinking_budget: int | None = 0


settings = Settings()
