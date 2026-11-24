"""Authentifizierung: prüft das Firebase-ID-Token, das die App mitschickt.

Die App meldet sich bei Firebase Authentication an und bekommt ein kurzlebiges
ID-Token. Dieses Token schickt sie im Header "Authorization: Bearer <token>".
Das Backend prüft die Signatur mit dem Firebase Admin SDK und erhält die uid.
Nur mit gültiger uid gibt es Zugriff - und nur auf die eigenen Meldungen.
"""
import logging

import firebase_admin
from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from firebase_admin import auth as firebase_auth

from .config import settings

logger = logging.getLogger(__name__)

_bearer = HTTPBearer(auto_error=False)


def init_firebase() -> None:
    """Initialisiert das Admin SDK einmalig.

    Ohne Schlüsseldatei: Auf Cloud Run wird automatisch das Dienstkonto genutzt,
    lokal die Anmeldung über "gcloud auth application-default login".
    """
    if not firebase_admin._apps:
        optionen = {"projectId": settings.google_cloud_project} if settings.google_cloud_project else None
        firebase_admin.initialize_app(options=optionen)


def aktuelle_uid(credentials: HTTPAuthorizationCredentials | None = Depends(_bearer)) -> str:
    """FastAPI-Abhängigkeit: liefert die uid der angemeldeten Person oder antwortet mit 401."""
    if credentials is None or credentials.scheme.lower() != "bearer":
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, detail="Nicht angemeldet.")
    try:
        token = firebase_auth.verify_id_token(credentials.credentials)
    except Exception as e:  # abgelaufen, gefälscht, falsches Projekt ...
        logger.info("Token abgelehnt: %s", type(e).__name__)
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, detail="Anmeldung ungültig oder abgelaufen.")
    return token["uid"]
