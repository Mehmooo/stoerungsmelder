"""Einstiegspunkt des Störungsmelder-Backends (FastAPI).

Endpunkte:
  GET  /health       - Lebenszeichen für Cloud Run
  POST /stoerung     - neue Meldung: Token prüfen -> Rate Limit -> KI -> Validierung -> Firestore
  GET  /stoerungen   - nur die eigenen Meldungen
"""
import logging
from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, HTTPException, Request, status
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.concurrency import run_in_threadpool

from . import speicher
from .auth import aktuelle_uid, init_firebase
from .config import settings
from .ki import bewerte_stoerung
from .schemas import StoerungAusgabe, StoerungEingabe

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
logger = logging.getLogger("stoerungsmelder")


@asynccontextmanager
async def lifespan(_app: FastAPI):
    init_firebase()
    yield


app = FastAPI(title="Störungsmelder-Backend", version="2.0", lifespan=lifespan)


@app.middleware("http")
async def begrenze_request_groesse(request: Request, call_next):
    """Lehnt übergroße Anfragen ab, bevor sie überhaupt gelesen werden."""
    laenge = request.headers.get("content-length")
    if laenge is not None and laenge.isdigit() and int(laenge) > settings.max_request_bytes:
        return JSONResponse(status_code=413, content={"detail": "Anfrage zu groß."})
    return await call_next(request)


@app.exception_handler(RequestValidationError)
async def validierungsfehler(_request: Request, _exc: RequestValidationError):
    """Verständliche Meldung statt technischer Details - und ohne den Eingabetext zurückzuspiegeln."""
    return JSONResponse(
        status_code=422,
        content={
            "detail": f"Die Beschreibung muss zwischen {settings.min_eingabe_zeichen} und "
                      f"{settings.max_eingabe_zeichen} Zeichen lang sein."
        },
    )


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}


@app.post("/stoerung", response_model=StoerungAusgabe, status_code=status.HTTP_201_CREATED)
async def neue_stoerung(eingabe: StoerungEingabe, uid: str = Depends(aktuelle_uid)) -> dict:
    erlaubt = await run_in_threadpool(speicher.pruefe_und_zaehle_rate_limit, uid)
    if not erlaubt:
        raise HTTPException(
            status.HTTP_429_TOO_MANY_REQUESTS,
            detail=f"Tageslimit von {settings.rate_limit_pro_tag} Meldungen erreicht. Bitte morgen erneut versuchen.",
        )

    ergebnis = await bewerte_stoerung(eingabe.beschreibung)
    # Protokolliert werden nur Metadaten, nie der Störungstext
    logger.info(
        "Meldung: uid=%s ki_status=%s tokens_ein=%s tokens_aus=%s",
        uid, ergebnis.status, ergebnis.tokens_eingabe, ergebnis.tokens_ausgabe,
    )

    return await run_in_threadpool(
        speicher.speichere_meldung,
        uid,
        eingabe.beschreibung,
        ergebnis.prioritaet,
        ergebnis.begruendung,
        ergebnis.status,
        ergebnis.tokens_eingabe,
        ergebnis.tokens_ausgabe,
    )


@app.get("/stoerungen", response_model=list[StoerungAusgabe])
def meine_stoerungen(uid: str = Depends(aktuelle_uid)) -> list[dict]:
    return speicher.lade_meldungen(uid)
