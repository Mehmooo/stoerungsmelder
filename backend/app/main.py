"""Einstiegspunkt des Störungsmelder-Backends (FastAPI)."""
import logging

from fastapi import FastAPI

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")

app = FastAPI(title="Störungsmelder-Backend", version="2.0")


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}
