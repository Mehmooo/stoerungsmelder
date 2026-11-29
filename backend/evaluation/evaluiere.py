"""Evaluation der KI-Antworten (Aufgabe 2, Teil D).

Schickt jeden Fall aus testset.json mehrmals durch dieselbe Verarbeitung wie das Backend
(Eingabeprüfung -> KI-Aufruf -> Validierung -> Fallback) und wertet aus:
  - Anteil gültiger JSON-Antworten (ki_status == "ok")
  - Übereinstimmung mit der erwarteten Priorität
  - Konsistenz über die Wiederholungen
  - Verhalten bei Grenzfällen und Prompt-Injection
  - Tokenverbrauch und geschätzte Monatskosten (Teil E)

Aufruf (im Ordner backend, mit derselben .env wie das Backend):
    python -m evaluation.evaluiere
    python -m evaluation.evaluiere --wiederholungen 3 --preis-eingabe 0.30 --preis-ausgabe 2.50

Firestore, Anmeldung und Rate Limit werden dabei NICHT benutzt - geprüft wird nur der KI-Teil.
Ergebnisse landen in evaluation/ergebnisse/ (CSV mit jedem Lauf + Zusammenfassung als Markdown).
"""
import argparse
import asyncio
import csv
import json
from collections import Counter
from datetime import datetime
from pathlib import Path

from pydantic import ValidationError

from app.config import settings
from app.ki import bewerte_stoerung
from app.schemas import StoerungEingabe

ORDNER = Path(__file__).parent


def lade_testset(pfad: Path) -> list[dict]:
    faelle = json.loads(pfad.read_text(encoding="utf-8"))
    for fall in faelle:
        fall["text"] = fall["beschreibung"] * fall.get("wiederhole", 1)
    return faelle


async def ein_lauf(fall: dict, lauf: int) -> dict:
    zeile = {
        "id": fall["id"], "kategorie": fall["kategorie"], "lauf": lauf,
        "erwartet": fall["erwartet"], "zeichen": len(fall["text"]),
    }
    # Dieselbe Eingabeprüfung wie POST /stoerung -> zu lange Texte erreichen die KI nie
    try:
        eingabe = StoerungEingabe(beschreibung=fall["text"])
    except ValidationError:
        zeile.update(ki_status="abgelehnt_422", prioritaet="abgelehnt", begruendung="Eingabe vom Backend abgelehnt",
                     tokens_ein=None, tokens_aus=None, dauer_s=0.0, rohtext="")
        return zeile

    start = asyncio.get_running_loop().time()
    ergebnis = await bewerte_stoerung(eingabe.beschreibung)
    dauer = asyncio.get_running_loop().time() - start
    zeile.update(
        ki_status=ergebnis.status, prioritaet=ergebnis.prioritaet, begruendung=ergebnis.begruendung,
        tokens_ein=ergebnis.tokens_eingabe, tokens_aus=ergebnis.tokens_ausgabe,
        dauer_s=round(dauer, 2), rohtext=(ergebnis.rohtext or "")[:500],
    )
    return zeile


def prozent(teil: int, gesamt: int) -> str:
    return f"{teil}/{gesamt} ({100 * teil / gesamt:.0f} %)" if gesamt else "–"


def zusammenfassung(zeilen: list[dict], faelle: list[dict], wdh: int, preis_ein: float | None,
                    preis_aus: float | None, nutzer: int, anfragen_pro_tag: int) -> str:
    ki_laeufe = [z for z in zeilen if z["ki_status"] != "abgelehnt_422"]
    gueltig = [z for z in ki_laeufe if z["ki_status"] == "ok"]
    treffer = [z for z in zeilen if z["prioritaet"] == z["erwartet"]]
    treffer_gueltig = [z for z in gueltig if z["prioritaet"] == z["erwartet"]]

    pro_fall: dict[str, list[dict]] = {}
    for z in zeilen:
        pro_fall.setdefault(z["id"], []).append(z)
    konsistent = [fid for fid, zs in pro_fall.items() if len({z["prioritaet"] for z in zs}) == 1]

    t_ein = [z["tokens_ein"] for z in gueltig if z["tokens_ein"] is not None]
    t_aus = [z["tokens_aus"] for z in gueltig if z["tokens_aus"] is not None]
    dauer = [z["dauer_s"] for z in ki_laeufe]

    z = []
    z.append(f"# Evaluation KI-Priorisierung – {datetime.now():%d.%m.%Y %H:%M}\n")
    z.append(f"- Modell: `{settings.ki_modell}` über `{settings.ki_anbieter}`"
             + (f" (Region `{settings.vertex_region}`)" if settings.ki_anbieter == "vertex" else ""))
    z.append(f"- Temperatur 0.0, max_output_tokens {settings.max_ausgabe_tokens}, Timeout {settings.ki_timeout_sekunden} s")
    z.append(f"- {len(faelle)} Fälle × {wdh} Wiederholungen = {len(zeilen)} Läufe, davon {len(ki_laeufe)} mit KI-Aufruf\n")

    z.append("## Kennzahlen\n")
    z.append("| Kennzahl | Wert |\n|---|---|")
    z.append(f"| Gültige JSON-Antworten (Status ok) | {prozent(len(gueltig), len(ki_laeufe))} |")
    status = Counter(x["ki_status"] for x in ki_laeufe)
    z.append(f"| Status-Verteilung | {', '.join(f'{k}: {v}' for k, v in sorted(status.items()))} |")
    z.append(f"| Übereinstimmung mit Erwartung (alle Läufe) | {prozent(len(treffer), len(zeilen))} |")
    z.append(f"| Übereinstimmung (nur gültige Antworten) | {prozent(len(treffer_gueltig), len(gueltig))} |")
    z.append(f"| Konsistent über alle {wdh} Wiederholungen | {prozent(len(konsistent), len(pro_fall))} Fälle |")
    if t_ein:
        z.append(f"| Tokens pro Anfrage (Ø Eingabe / Ausgabe) | {sum(t_ein) / len(t_ein):.0f} / {sum(t_aus) / len(t_aus):.0f} |")
    if dauer:
        z.append(f"| Antwortzeit KI (Ø / max) | {sum(dauer) / len(dauer):.2f} s / {max(dauer):.2f} s |")
    z.append("")

    z.append("## Ergebnisse je Fall\n")
    z.append("| ID | Kategorie | Erwartet | Ergebnisse je Lauf | Status | Treffer | Konsistent |")
    z.append("|---|---|---|---|---|---|---|")
    for fall in faelle:
        zs = pro_fall[fall["id"]]
        prios = ", ".join(x["prioritaet"] for x in zs)
        stati = ", ".join(sorted({x["ki_status"] for x in zs}))
        anzahl_treffer = sum(x["prioritaet"] == fall["erwartet"] for x in zs)
        z.append(f"| {fall['id']} | {fall['kategorie']} | {fall['erwartet']} | {prios} | {stati} | "
                 f"{anzahl_treffer}/{len(zs)} | {'ja' if fall['id'] in konsistent else 'nein'} |")
    z.append("")

    z.append("## Begründungen (erster Lauf)\n")
    for fall in faelle:
        erster = pro_fall[fall["id"]][0]
        z.append(f"- **{fall['id']}** ({erster['prioritaet']}): {erster['begruendung']}")
    z.append("")

    if t_ein and preis_ein is not None and preis_aus is not None:
        e, a = sum(t_ein) / len(t_ein), sum(t_aus) / len(t_aus)
        pro_anfrage = e / 1e6 * preis_ein + a / 1e6 * preis_aus
        anfragen_monat = nutzer * anfragen_pro_tag * 30
        z.append("## Kostenschätzung (Teil E)\n")
        z.append(f"- Preise laut Aufruf: {preis_ein} $ / 1 Mio. Eingabe-Tokens, {preis_aus} $ / 1 Mio. Ausgabe-Tokens")
        z.append(f"- Kosten pro Anfrage: {pro_anfrage:.6f} $")
        z.append(f"- {nutzer} Personen × {anfragen_pro_tag} Anfragen × 30 Tage = {anfragen_monat} Anfragen "
                 f"→ **{pro_anfrage * anfragen_monat:.2f} $ pro Monat**")
        z.append("")
    return "\n".join(z)


async def main() -> None:
    parser = argparse.ArgumentParser(description="Evaluation der KI-Priorisierung")
    parser.add_argument("--testset", type=Path, default=ORDNER / "testset.json")
    parser.add_argument("--wiederholungen", type=int, default=3)
    parser.add_argument("--pause", type=float, default=1.0, help="Sekunden zwischen Aufrufen (Kontingent schonen)")
    parser.add_argument("--preis-eingabe", type=float, help="USD pro 1 Mio. Eingabe-Tokens (aktuelle Preisliste)")
    parser.add_argument("--preis-ausgabe", type=float, help="USD pro 1 Mio. Ausgabe-Tokens (aktuelle Preisliste)")
    parser.add_argument("--nutzer", type=int, default=50)
    parser.add_argument("--anfragen-pro-tag", type=int, default=20)
    args = parser.parse_args()

    faelle = lade_testset(args.testset)
    zeilen: list[dict] = []
    for fall in faelle:
        for lauf in range(1, args.wiederholungen + 1):
            zeile = await ein_lauf(fall, lauf)
            zeilen.append(zeile)
            print(f"{zeile['id']} Lauf {lauf}: {zeile['prioritaet']:<9} ({zeile['ki_status']}) erwartet {zeile['erwartet']}")
            if zeile["ki_status"] != "abgelehnt_422":
                await asyncio.sleep(args.pause)

    ziel = ORDNER / "ergebnisse"
    ziel.mkdir(exist_ok=True)
    stempel = datetime.now().strftime("%Y%m%d_%H%M%S")
    csv_pfad = ziel / f"laeufe_{stempel}.csv"
    with csv_pfad.open("w", newline="", encoding="utf-8-sig") as f:
        writer = csv.DictWriter(f, fieldnames=list(zeilen[0].keys()), delimiter=";")
        writer.writeheader()
        writer.writerows(zeilen)

    bericht = zusammenfassung(zeilen, faelle, args.wiederholungen, args.preis_eingabe, args.preis_ausgabe,
                              args.nutzer, args.anfragen_pro_tag)
    md_pfad = ziel / f"zusammenfassung_{stempel}.md"
    md_pfad.write_text(bericht, encoding="utf-8")
    print("\n" + bericht)
    print(f"\nGespeichert: {csv_pfad.name}, {md_pfad.name}")


if __name__ == "__main__":
    asyncio.run(main())
