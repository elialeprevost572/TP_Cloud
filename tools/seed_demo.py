#!/usr/bin/env python3
"""Crée l'espace de démonstration LUM, isolé de tout projet réel, et y charge le Bingo Book et des chapitres.

    python3 tools/seed_demo.py                          # extrait fourni dans seed/
    python3 tools/seed_demo.py --source "Bingo Book.pdf"  # PDF complet

Le compte de démonstration est demo@lum.local. Son espace est marqué « démo » (is_demo).
L'import passe d'abord en aperçu (dryRun) ; le rapport d'anomalies est écrit dans seed/rapport-import.md.
"""
from __future__ import annotations

import argparse
import json
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools" / "bingo-importer"))
import bingo_import  # noqa: E402

CHAPTERS = [
    # (fichier, tome, partie, numéro, titre, libellé narratif, clé de tri année*10000+ordinal)
    ("01-la-relève.md", 2, "Partie 1 — Après la défection", "1", "La relève", "Fin d'été 2005", 20050800),
    ("02-le-raid.md", 4, "Partie 1 — La guérilla", "1", "Le raid", "Arrivée au camp 2007", 20070150),
    ("03-manhattan.md", 4, "Partie 2 — Manhattan", "7", "Manhattan", "Bataille de Manhattan 2007", 20070600),
]


class Api:
    def __init__(self, catalog: str, characters: str, analysis: str) -> None:
        self.urls = {"catalog": catalog, "characters": characters, "analysis": analysis}
        self.token = None
        self.workspace = None

    def call(self, service: str, method: str, path: str, body=None, query: str = ""):
        data = None if body is None else json.dumps(body).encode()
        req = urllib.request.Request(f"{self.urls[service]}{path}{query}", data=data, method=method)
        req.add_header("Content-Type", "application/json")
        if self.token:
            req.add_header("Authorization", f"Bearer {self.token}")
        if self.workspace:
            req.add_header("X-Workspace-Id", self.workspace)
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                raw = r.read()
                return json.loads(raw) if raw and r.headers.get_content_type() == "application/json" else raw.decode()
        except urllib.error.HTTPError as e:
            raise SystemExit(f"{method} {path} → {e.code} : {e.read().decode()[:400]}")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--source", type=Path, default=ROOT / "seed" / "bingo-book-extrait.txt")
    ap.add_argument("--email", default="demo@lum.local")
    ap.add_argument("--password", default="demo-lum-2026")
    ap.add_argument("--catalog", default="http://localhost:8081/api/catalog")
    ap.add_argument("--characters", default="http://localhost:8082/api/characters")
    ap.add_argument("--analysis", default="http://localhost:8083/api/analysis")
    args = ap.parse_args()
    api = Api(args.catalog, args.characters, args.analysis)

    # 1. Compte de démonstration (créé s'il n'existe pas)
    try:
        tokens = api.call("catalog", "POST", "/auth/login", {"email": args.email, "password": args.password})
    except SystemExit:
        tokens = api.call("catalog", "POST", "/auth/register",
                          {"email": args.email, "password": args.password, "displayName": "Démo", "demo": True})
    api.token = tokens["accessToken"]
    me = api.call("catalog", "GET", "/auth/me")
    api.workspace = me["workspaces"][0]["id"]
    if api.call("catalog", "GET", "/series"):
        print("L'espace de démonstration contient déjà une série : rien à faire.")
        return 0

    # 2. Bibliothèque
    universe = api.call("catalog", "POST", "/universes", {"name": "Colonie des Sang-Mêlé", "genre": "Fantasy mythologique",
                                                         "description": "Univers de démonstration (données fictives)."})
    series = api.call("catalog", "POST", "/series", {"universeId": universe["id"], "title": "Archives de la Colonie",
                                                    "synopsis": "Série de démonstration, 2004–2008."})
    books = []
    for i, year in enumerate(range(2004, 2009), start=1):
        books.append(api.call("catalog", "POST", "/books", {"seriesId": series["id"], "title": f"Tome {i} — {year}", "volumeNumber": i}))
    print(f"Série « {series['title']} » et {len(books)} tomes créés.")

    # 3. Bingo Book : analyse, aperçu, puis import réel
    result = bingo_import.parse_file(args.source)
    bundle = {"characters": result["characters"], "seriesId": series["id"], "bookIds": [b["id"] for b in books]}
    (ROOT / "seed" / "rapport-import.md").write_text(bingo_import.report_md(result, bundle), encoding="utf-8")
    preview = api.call("characters", "POST", "/import/bundle", bundle, "?dryRun=true")
    print(f"Aperçu : {len(preview['created'])} personnages, {preview['snapshots']} relevés, "
          f"{preview['snapshotsAbove100']} au-delà de 100, sauvetages non résolus : {preview['unresolvedRescues']}")
    report = api.call("characters", "POST", "/import/bundle", bundle)
    print(f"Import : {len(report['created'])} personnages créés, {len(report['skippedExisting'])} déjà présents.")

    # 4. Dictionnaire de l'analyse (synchrone, pour ne pas dépendre du délai de l'outbox)
    time.sleep(2)
    api.call("analysis", "POST", "/dictionary/sync")

    # 5. Chapitres
    parts: dict[tuple[int, str], str] = {}
    for fname, tome, part, number, title, label, key in CHAPTERS:
        book = books[tome - 1]
        if (tome, part) not in parts:
            parts[(tome, part)] = api.call("catalog", "POST", f"/books/{book['id']}/parts", {"title": part})["id"]
        text = (ROOT / "seed" / "chapitres" / fname).read_text(encoding="utf-8")
        r = api.call("catalog", "POST", "/chapters/import", {
            "bookId": book["id"], "partId": parts[(tome, part)], "displayNumber": number, "title": title,
            "narrativeLabel": label, "narrativeSortKey": key, "text": text, "filename": fname})
        print(f"Chapitre « {title} » importé (version {r['versionNumber']}, {r['wordCount']} mots) : analyse en attente.")
    print(f"\nConnexion : {args.email} / {args.password}")
    print(f"Rapport d'import : {ROOT / 'seed' / 'rapport-import.md'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
