#!/usr/bin/env python3
"""Convertit le Bingo Book (PDF ou texte) en lot JSON pour l'API LUM.

Usage :
    python3 bingo_import.py BINGO.pdf -o bundle.json --report rapport.md
    python3 bingo_import.py seed/bingo-book-extrait.txt -o bundle.json

Principes :
- les valeurs d'origine ne sont jamais modifiées (une statistique absente reste absente, jamais 0) ;
- « proposé », « proposition narrative », « (fiction) », « à confirmer » donnent un statut non confirmé ;
- tout ce qui n'est pas reconnu, ou qui se contredit dans le PDF, est listé dans le rapport.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import unicodedata
from dataclasses import dataclass, field
from pathlib import Path

STATS = ("FOR", "VIT", "TEC", "POU", "END")
FIELD_RE = re.compile(
    r"^(Bungalow|Commandement|Rang|Armes?|Spécialité|Pouvoirs spéciaux|Techniques secrètes|Classification exceptionnelle"
    r"|Hébergement|Évaluation générale|Remarque(?: de continuité)?)\s*:\s*(.*)$")
YEAR_RE = re.compile(r"^(\d{4})(?:[–-](\d{4}))?\s*(?:—|-)\s*(.*)$", re.S)
YEAR_RANGE_ONLY_RE = re.compile(r"^(\d{4})[–-](\d{4})\.?\s+(.*)$", re.S)
RANK_CODE = r"(X|[DCBAS][+-]?)"
SKIP_RE = re.compile(r"^(BINGO BOOK|Archives de la Colonie|Colonie des Sang-Mêlé|On poursuit|Je conserve)")
LETTER_HEADING_RE = re.compile(r"^[A-Z](?:\s*[,&]\s*[A-Z])*\s*—\s*Personnages$")


def norm(s: str) -> str:
    s = unicodedata.normalize("NFD", s.replace("’", "'"))
    return "".join(c for c in s if unicodedata.category(c) != "Mn").lower().strip()


# Ordre des moments dans une année (ordinal de la date narrative). Les expressions longues sont testées d'abord.
ORDINALS = [
    ("mort pendant la bataille du labyrinthe", 550), ("apres les evenements du labyrinthe", 600),
    ("apres le labyrinthe", 600), ("bataille du labyrinthe", 500),
    ("avant le bain dans le styx", 500), ("apres le bain dans le styx", 520), ("avant le styx", 500), ("apres le styx", 520),
    ("mort durant la bataille de manhattan", 650), ("mort a manhattan", 650), ("guerilla et manhattan", 600),
    ("bataille de manhattan", 600), ("apres manhattan", 700), ("a manhattan", 600), ("manhattan", 600),
    ("guerilla", 400), ("raid", 250), ("debut et fin d'ete", 200), ("effectif estival", 200), ("debut d'ete", 200),
    ("debut", 200), ("fin d'ete", 800), ("ete", 200), ("arrivee", 150), ("sauvetage", 150), ("installation", 180),
    ("entrainement", 300), ("retour", 300), ("reconstruction", 200), ("defection", 500), ("depart", 800),
    ("mort durant l'annee", 100), ("apres 2007", 9000),
]


def ordinal(label: str | None) -> int:
    if not label:
        return 0
    n = norm(label)
    for key, o in ORDINALS:
        if key in n:
            return o
    return 100


def event_name(label: str | None) -> str | None:
    if not label:
        return None
    n = norm(label)
    if "apres" in n or n.startswith("mort"):
        return None
    if "labyrinthe" in n:
        return "Bataille du Labyrinthe"
    if "manhattan" in n:
        return "Bataille de Manhattan"
    if "guerilla" in n:
        return "Guérilla contre Cronos"
    return None


def date(year: int | None, label: str | None = None) -> dict | None:
    if year is None:
        return None
    return {"year": year, "label": label, "ordinal": ordinal(label)}


def split_list(s: str) -> list[str]:
    """Découpe « a, b et c » en respectant les parenthèses."""
    s = s.strip().rstrip(".")
    parts, depth, cur = [], 0, ""
    for ch in s:
        depth += ch == "("
        depth -= ch == ")"
        if ch == "," and depth == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += ch
    parts.append(cur)
    parts = [p.strip() for p in parts if p.strip()]
    if parts:
        last = parts[-1]
        m = re.search(r"\s+et\s+(?![^()]*\))", last)
        # « capacité à repérer X et à comprendre Y » : un seul élément, on ne coupe pas devant une préposition
        if m and not re.match(r"(à|a|de|des|du|d'|en|par|pour|sur|dans)\b", last[m.end():]):
            parts[-1:] = [last[:m.start()].strip(), last[m.end():].strip()]
    return [p for p in parts if p]


def first_sentence(s: str) -> tuple[str, str]:
    m = re.search(r"\.\s+(?=[A-ZÉÈÀ])", s)
    if not m:
        return s.strip(), ""
    return s[:m.start()].strip(), s[m.end():].strip()


@dataclass
class Character:
    display_name: str
    names: list = field(default_factory=list)
    data: dict = field(default_factory=dict)
    description: list = field(default_factory=list)
    anomalies: list = field(default_factory=list)
    chain_ranks: list = field(default_factory=list)
    snapshot_ranks: list = field(default_factory=list)


class Parser:
    def __init__(self) -> None:
        self.characters: list[Character] = []
        self.unrecognized: list[str] = []
        self.skipped: list[str] = []
        self.cur: Character | None = None
        self.mode = "fields"
        self.category: str | None = None

    # ---------- entrée
    def feed(self, paragraphs: list[str]) -> None:
        for i, p in enumerate(paragraphs):
            p = p.strip()
            if not p:
                continue
            nxt = paragraphs[i + 1].strip() if i + 1 < len(paragraphs) else ""
            lines = p.split("\n")
            if SKIP_RE.match(p) or LETTER_HEADING_RE.match(p):
                self.skipped.append(p[:80])
                continue
            if self.is_name(lines[0]) and (nxt.startswith("Bungalow") or (len(lines) > 1 and lines[1].startswith("Bungalow"))):
                self.start_character(lines[0])
                if len(lines) > 1:
                    self.paragraph("\n".join(lines[1:]))
                continue
            if self.cur is None:
                self.unrecognized.append(p[:120])
                continue
            self.paragraph(p)

    @staticmethod
    def is_name(line: str) -> bool:
        line = line.strip()
        return (0 < len(line.split()) <= 6 and ":" not in line and line[0].isupper() and not line.endswith(".")
                and not YEAR_RE.match(line))

    def start_character(self, line: str) -> None:
        line = line.strip()
        alt = None
        m = re.match(r"^(.*?)\s*\((.+)\)$", line)
        if m:
            line, alt = m.group(1).strip(), m.group(2).strip()
        first, _, last = line.partition(" ")
        c = Character(display_name=line)
        c.names.append({"kind": "PRENOM", "value": first})
        if alt:
            alt_first = alt.split(" ")[0]
            if alt_first != first:
                c.names.append({"kind": "PRENOM", "value": alt_first})
        if last:
            c.names.append({"kind": "NOM", "value": last})
        for k in ("ranks", "snapshots", "memberships", "commands", "weapons", "powers", "techniques", "specialties", "events", "rescues"):
            c.data[k] = []
        if any(norm(x.display_name) == norm(line) for x in self.characters):
            c.anomalies.append("Nom déjà utilisé par une autre fiche : homonyme à distinguer")
        self.characters.append(c)
        self.cur = c
        self.mode = "fields"
        self.category = None

    # ---------- paragraphes
    def paragraph(self, p: str) -> None:
        c = self.cur
        if YEAR_RANGE_ONLY_RE.match(p) and not YEAR_RE.match(p):
            c.description.append(p)
            return
        m = YEAR_RE.match(p)
        if m and m.group(2):  # « 2006–2008. Aucune ... » ou « 2004–2006 — Avant ... »
            c.description.append(p)
            return
        if m:
            self.mode = "timeline"
            self.snapshot(int(m.group(1)), m.group(3).replace("\n", " "))
            return
        if self.mode in ("techniques", "weapons") and not FIELD_RE.match(p.split("\n")[0]):
            if self.mode == "weapons" and p.lstrip().startswith("●"):
                self.weapon_bullet(p.replace("\n", " "))
                return
            if self.mode == "techniques":
                self.technique(p.replace("\n", " "))
                return
        # Lignes de rubriques (éventuellement plusieurs dans un même bloc, avec des lignes de continuation)
        fields: list[list[str]] = []
        for line in p.split("\n"):
            fm = FIELD_RE.match(line.strip())
            if fm:
                fields.append([fm.group(1), fm.group(2)])
            elif line.strip().startswith("Technique secrète —"):
                fields.append(["Technique secrète", line.strip()[len("Technique secrète —"):].strip()])
            elif fields:
                fields[-1][1] += " " + line.strip()
            else:
                fields.append(["?", line.strip()])
        for name, value in fields:
            self.field(name, value.strip())

    def field(self, name: str, v: str) -> None:
        c = self.cur
        d = c.data
        if name == "Bungalow":
            self.bungalow(v)
        elif name == "Commandement":
            self.command(v)
        elif name == "Rang":
            self.rank_chain(v)
        elif name == "Arme":
            d["weapons"].append(self.weapon_item(v))
        elif name == "Armes":
            self.mode = "weapons"
            if v:
                d["weapons"].append(self.weapon_item(v))
        elif name == "Spécialité":
            self.mode = "fields"
            d["specialties"] += [{"name": s} for s in split_list(v)]
        elif name == "Pouvoirs spéciaux":
            self.mode = "fields"
            listing, rest = first_sentence(v)
            d["powers"] += [{"name": s[:1].upper() + s[1:]} for s in split_list(listing)]
            if rest:
                c.description.append("Pouvoirs : " + rest)
        elif name == "Techniques secrètes":
            self.mode = "techniques"
            if v:
                self.technique(v)
        elif name == "Technique secrète":
            self.technique(v)
        elif name in ("Classification exceptionnelle", "Hébergement"):
            c.description.append(f"{name} : {v}")
        elif name == "Évaluation générale":
            c.description.append(v)
        elif name.startswith("Remarque"):
            c.description.append("Remarque : " + v)
            c.anomalies.append("Remarque de continuité : " + v[:160])
        elif self.mode == "techniques":
            self.technique(v)
        else:
            self.unrecognized.append(f"{c.display_name} : {v[:120]}")

    def bungalow(self, v: str) -> None:
        d = self.cur.data
        parts = [x.strip() for x in v.split("·")]
        org = parts[0].rstrip(".")
        org_name, _, comment = org.partition(",")
        d["memberships"].append({"organization": org_name.strip(), "relationKind": "AFFILIATION",
                                 "comment": comment.strip() or None,
                                 "status": "PROVISOIRE" if "indétermin" in comment else "CONFIRME"})
        for part in parts[1:]:
            m = re.match(r"^Parent divin( proposé)?\s*:\s*(.+)$", part)
            if m:
                name, _, desc = m.group(2).partition(",")
                d["memberships"].append({"organization": name.strip().rstrip("."), "relationKind": "PARENT",
                                         "status": "PROVISOIRE" if m.group(1) else "CONFIRME",
                                         "comment": desc.strip() or None})
            else:
                self.cur.description.append(part)

    def command(self, v: str) -> None:
        c = self.cur
        n = norm(v)
        if "aucune chefferie" in n:
            c.description.append("Commandement : " + v)
            return
        to_m = re.search(r"(?:jusqu'(?:à|en)|avant)\D{0,40}?(\d{4})", v)
        to_year = int(to_m.group(1)) if to_m else None
        years = [int(y) for y in re.findall(r"\b(\d{4})\b", v)]
        from_year = None
        span = re.search(r"(\d{4})[–-](\d{4})", v)
        if span:
            from_year, to_year = int(span.group(1)), int(span.group(2))
        elif re.search(r"à partir de|déjà en fonction|après|depuis|en fonction en", v):
            cand = [y for y in years if y != to_year]
            from_year = cand[0] if cand else None
        uncertain = re.search(r"confirmer|possible|non confirm|non établi|préciser|à dater|plausible|non datée|éventuel", n)
        proposed = "proposition" in n or "proposée" in n
        status = "A_VERIFIER" if uncertain else ("PROVISOIRE" if proposed else "CONFIRME")
        func = "Chef de bungalow" if re.search(r"\bchef(fe)?\b", n) else "Responsabilité"
        org = next((m["organization"] for m in c.data["memberships"] if m["relationKind"] == "AFFILIATION"), None)
        c.data["commands"].append({"organization": org, "function": func, "from": date(from_year), "to": date(to_year),
                                   "status": status, "comment": v})

    def rank_chain(self, v: str) -> None:
        c = self.cur
        prev_year = None
        for seg in v.split("→"):
            seg = seg.strip().rstrip(".")
            m = re.match(RANK_CODE + r"(?![A-Za-z])(.*)$", seg)
            if not m:
                c.anomalies.append(f"Segment de rang non reconnu : « {seg} »")
                continue
            code, rest = m.group(1), m.group(2)
            # « conservé en 2008 » ne date pas l'obtention du rang
            rest = re.split(r",\s*conserv", rest)[0]
            ym = re.search(r"(\d{4})", rest)
            year = int(ym.group(1)) if ym else prev_year
            label = None
            nr = norm(rest)
            if "apres manhattan" in nr:
                label = "Après Manhattan"
            elif "manhattan" in nr:
                label = "Bataille de Manhattan"
            elif "debut" in nr:
                label = "Début d'été"
            if year is None:
                c.anomalies.append(f"Rang {code} sans année : « {seg} »")
                continue
            prev_year = year
            c.chain_ranks.append({"code": code, "date": date(year, label), "comment": seg if "conserv" in seg else None})

    def weapon_item(self, v: str) -> dict:
        v = v.strip()
        m = re.match(r"^([A-Z][\w'’ -]{1,40}?)\s*(?:,|:)\s*(.+)$", v)
        if m and len(m.group(1).split()) <= 4 and norm(m.group(1).split()[0]) not in ("un", "une", "deux", "des", "le", "la", "les"):
            return {"name": m.group(1).strip(), "description": m.group(2).strip()}
        short = re.split(r",| accompagn| avec | dont | qui ", v, maxsplit=1)[0].strip().rstrip(".")
        name = short[:1].upper() + short[1:]
        return {"name": name[:120], "description": v}

    def weapon_bullet(self, p: str) -> None:
        c = self.cur
        p = p.lstrip("●•- ").strip()
        name, _, desc = p.partition(" : ")
        item = {"name": name.strip(), "description": desc.strip() or None}
        m = re.match(r"^(.*?)\s*\((.+)\)$", item["name"])
        if m:
            item["name"] = m.group(1).strip()
            note = m.group(2)
            ym = re.search(r"(\d{4})", note)
            if ym:
                item["date"] = date(int(ym.group(1)), note[:1].upper() + note[1:])
                item["status"] = "A_VERIFIER"
        c.data["weapons"].append(item)

    def technique(self, p: str) -> None:
        c = self.cur
        p = p.strip().lstrip("●•").strip()
        hm = re.match(r"^\d+\.\s+(.+)$", p)
        if hm and len(p) < 90 and "." not in hm.group(1):
            self.category = hm.group(1).strip()
            return
        item: dict = {"category": self.category}
        m = re.match(r"^(.+?)\s+—\s+" + RANK_CODE + r"\s*\((\d{4})\)\.\s*(.*)$", p)
        if m:
            item.update(name=m.group(1), description=m.group(4) or None, date=date(int(m.group(3))))
            item["description"] = f"[Rang {m.group(2)}] " + (item["description"] or "")
        else:
            m = re.match(r"^(.+?)\s+—\s+Technique ultime\s*[.:]\s*(.*)$", p)
            if m:
                item.update(name=m.group(1), description=m.group(2) or None, ultimate=True)
            else:
                m = re.match(r"^(.+?)\s+—\s+Technique combinée([^.]*)\.\s*(.*)$", p)
                if m:
                    item.update(name=m.group(1), description=(m.group(2).strip() + " " + m.group(3)).strip(), category="Technique combinée")
                else:
                    m = re.match(r"^([^.:]{2,60}?)\s*:\s+(.+)$", p) or re.match(r"^([^.]{2,60})\.\s+(.+)$", p)
                    if not m:
                        c.anomalies.append(f"Technique non reconnue : « {p[:80]} »")
                        return
                    item.update(name=m.group(1), description=m.group(2))
        item["name"] = item["name"].strip()
        c.data["techniques"].append(item)

    # ---------- relevés datés
    def snapshot(self, year: int, text: str) -> None:
        c = self.cur
        d = c.data
        header, rest = first_sentence(text)
        if not rest and header.endswith("."):
            header = header.rstrip(".")
        header = header.rstrip(".")
        age = None
        label_parts = []
        for part in [x.strip() for x in header.split(",")]:
            am = re.match(r"^(\d+) ans", part)
            if am:
                age = int(am.group(1))
            elif part:
                label_parts.append(part)
        label = ", ".join(label_parts) or None
        when = date(year, label)
        body = rest
        values = {k: int(v) for k, v in re.findall(r"\b(FOR|VIT|TEC|POU|END)\s+(\d+)", text)}
        rank_m = re.search(r"Rang(?: atteint)?\s*:\s*" + RANK_CODE + r"(?![A-Za-z])", body)
        if rank_m and re.search(r"Rang(?: atteint)?\s*:\s*" + RANK_CODE + r",\s*puis", body):
            c.anomalies.append(f"{year} {label or ''} : rang double « {body[rank_m.start():rank_m.start() + 40]} » (premier retenu)")
        state_m = re.search(r"État\s*:\s*(.+?)(?:\.\s|\.$|$)", body)
        role_m = re.search(r"Rôle( proposé)?\s*:\s*(.+?)(?:\.\s|\.$)", body)
        state = state_m.group(1).strip() if state_m else None
        role = (role_m.group(2).strip() + (" (proposé)" if role_m.group(1) else "")) if role_m else None
        hypothesis = "(fiction)" in text
        n = norm(text)
        nh = norm(header)

        if values:
            d["snapshots"].append({"date": when, "ageStated": age, "values": values,
                                   "rankCode": rank_m.group(1) if rank_m else None, "state": state, "role": role,
                                   "comment": body or None, "status": "PROVISOIRE" if hypothesis else "CONFIRME",
                                   "eventName": event_name(label)})
        elif rest or label:
            c.description.append(f"{year} — {text}")
        if rank_m:
            c.snapshot_ranks.append({"code": rank_m.group(1), "date": when})

        # Événements de fin de parcours ou de changement d'allégeance
        if nh.startswith("mort") or "deces confirme" in n:
            prop = re.search(r"Proposition narrative\s*:\s*(.+)$", text)
            d["events"].append({"kind": "DECES", "date": when, "status": "CONFIRME" if "confirme" in n else "PROVISOIRE",
                                "comment": prop.group(1).strip() if prop else None})
        if nh.startswith("defection") or re.search(r"rejoint (l'armee de|les forces de)? ?luke", n):
            d["events"].append({"kind": "DEFECTION", "date": when, "comment": body or None})
            for m in d["memberships"]:
                if m["relationKind"] == "AFFILIATION" and not m.get("to"):
                    m["to"] = when
            d["memberships"].append({"organization": "Forces de Luke", "orgType": "FACTION", "relationKind": "AFFILIATION", "from": when})
        if nh.startswith("retour"):
            d["events"].append({"kind": "RETOUR", "date": when, "comment": body or None})
            for m in d["memberships"]:
                if m.get("orgType") == "FACTION" and not m.get("to"):
                    m["to"] = when
            home = next((m["organization"] for m in d["memberships"] if m["relationKind"] == "AFFILIATION" and m.get("orgType") != "FACTION"), None)
            if home:
                d["memberships"].append({"organization": home, "relationKind": "AFFILIATION", "from": when})
        if nh.startswith("depart"):
            d["events"].append({"kind": "DEPART", "date": when, "comment": body or None})

        # Sauvetages : « Sauvé(e) [...] par Edith [et X] »
        for m in re.finditer(r"[Ss]auvée?s?\b(?: une nouvelle fois)?(.{0,80}?)\bpar ([A-ZÉ]\w+(?: [A-Z]\w+)?)(?: et ([A-ZÉ]\w+(?: [A-Z]\w+)?))?([^.]*)", text):
            danger = (m.group(1) + m.group(4)).strip(" ,") or None
            for rescuer in filter(None, (m.group(2), m.group(3))):
                d["rescues"].append({"rescuerName": rescuer, "date": when, "danger": danger})
        for m in re.finditer(r"sauvetage par ([A-ZÉ]\w+)([^.]*)", text):
            d["rescues"].append({"rescuerName": m.group(1), "date": when, "danger": m.group(2).strip(" ,") or None})

        # Acquisitions mentionnées dans le relevé
        for m in re.finditer(r"Acquisition de (?:la |le |l')?(.+?)(?: aux alentours[^.]*)?\.", text):
            name = m.group(1).strip()
            known = next((w for w in d["weapons"] if norm(w["name"]) == norm(name)), None)
            if known:
                if known.get("date") and known["date"]["year"] != year:
                    c.anomalies.append(f"{name} : date d'en-tête « {known['date']['label']} » contredite par le relevé "
                                       f"« {year} — {label} » (acquisition). Statut À VÉRIFIER, à trancher par l'auteur.")
                    known["status"] = "A_VERIFIER"
                    known["description"] = (known.get("description") or "") + f" [Acquisition aussi indiquée : {year} — {label}]"
                elif not known.get("date"):
                    known["date"] = when
            elif not any(norm(p["name"]) == norm(name) for p in d["powers"]):
                d["powers"].append({"name": name[:1].upper() + name[1:], "date": when})

    # ---------- finalisation
    def resolve_short_names(self) -> None:
        """« Will Solace » désigne William Solace : même nom, prénom abrégé. On ajoute l'alias et on le signale."""
        by_norm = {norm(c.display_name): c for c in self.characters}
        for c in self.characters:
            for r in c.data["rescues"]:
                name = r["rescuerName"]
                if norm(name) in by_norm or len(name.split()) < 2:
                    continue
                first, last = name.split(" ", 1)
                match = [x for x in self.characters if x.display_name.split(" ", 1)[-1] == last
                         and norm(x.display_name.split(" ")[0]).startswith(norm(first)) and x is not c]
                if len(match) == 1:
                    target = match[0]
                    target.data.setdefault("aliases", [])
                    for a in (name, first):
                        if a not in [x["value"] for x in target.data["aliases"]]:
                            target.data["aliases"].append({"value": a, "category": "SURNOM"})
                    target.anomalies.append(f"Alias « {name} » ajouté (utilisé dans la fiche de {c.display_name})")
                    r["rescuerName"] = target.display_name

    def finish(self) -> dict:
        self.resolve_short_names()
        out = []
        for c in self.characters:
            ranks = []
            for r in c.chain_ranks:
                better = next((s for s in c.snapshot_ranks if s["code"] == r["code"] and s["date"]["year"] == r["date"]["year"]), None)
                ranks.append({"code": r["code"], "date": better["date"] if better else r["date"], "comment": r["comment"]})
            for s in c.snapshot_ranks:
                same = [r for r in c.chain_ranks if r["code"] == s["code"]]
                if not same:
                    ranks.append({"code": s["code"], "date": s["date"], "status": "A_VERIFIER",
                                  "comment": "Rang indiqué dans un relevé mais absent de la chaîne de rangs"})
                    c.anomalies.append(f"Rang {s['code']} ({s['date']['year']} {s['date']['label'] or ''}) absent de la chaîne")
                elif s["date"]["year"] < min(r["date"]["year"] for r in same):
                    # Rang atteint plus tôt que ne le dit la chaîne : les deux informations sont gardées.
                    ranks.append({"code": s["code"], "date": s["date"], "status": "A_VERIFIER",
                                  "comment": "Rang indiqué dans un relevé antérieur à la chaîne de rangs"})
                    c.anomalies.append(f"Rang {s['code']} : chaîne {[r['date']['year'] for r in same]} / relevé "
                                       f"{s['date']['year']} {s['date']['label'] or ''}")
            seen = set()
            unique = []
            for r in ranks:
                key = (r["code"], r["date"]["year"], r["date"]["label"])
                if key not in seen:
                    seen.add(key)
                    unique.append(r)
            above = [s for s in c.data["snapshots"] if any(v > 100 for v in s["values"].values())]
            if above:
                c.anomalies.append(f"{len(above)} relevé(s) au-delà de 100 (accepté : pas de plafond par défaut)")
            item = {"displayName": c.display_name, "names": c.names,
                    "description": "\n\n".join(c.description) or None, "ranks": unique, **{k: v for k, v in c.data.items() if k != "ranks"}}
            out.append({"character": item, "anomalies": c.anomalies})
        return {"characters": [o["character"] for o in out], "anomalies": {o["character"]["displayName"]: o["anomalies"] for o in out if o["anomalies"]},
                "unrecognized": self.unrecognized, "skipped": self.skipped}


# ---------- lecture des sources
def paragraphs_from_text(text: str) -> list[str]:
    return [p for p in re.split(r"\n\s*\n", text.replace("\r\n", "\n")) if p.strip()]


def paragraphs_from_pdf(path: Path) -> list[str]:
    import fitz  # PyMuPDF

    blocks: list[str] = []
    with fitz.open(path) as doc:
        for page in doc:
            for b in page.get_text("blocks", sort=True):
                if b[6] != 0:  # 0 = texte
                    continue
                t = "\n".join(line.rstrip() for line in b[4].strip().split("\n"))
                if t:
                    blocks.append(t)
    # Recollage des paragraphes coupés par un changement de page ou de bloc
    merged: list[str] = []
    for t in blocks:
        if merged and not re.search(r"[.:!?»)]$", merged[-1]) and t[:1].islower():
            merged[-1] += " " + t
        else:
            merged.append(t)
    # Dans un bloc PDF, une ligne qui ne commence pas une rubrique prolonge la précédente
    out = []
    for p in merged:
        lines = p.split("\n")
        joined: list[str] = []
        for line in lines:
            if not joined or FIELD_RE.match(line) or line.startswith(("Technique secrète —", "●")):
                joined.append(line)
            else:
                joined[-1] += " " + line
        out.append("\n".join(joined))
    return out


def report_md(result: dict, bundle: dict) -> str:
    chars = bundle["characters"]
    lines = ["# Rapport d'import du Bingo Book", "",
             f"- Fiches lues : {len(chars)}",
             f"- Relevés : {sum(len(c['snapshots']) for c in chars)}",
             f"- Rangs datés : {sum(len(c['ranks']) for c in chars)}",
             f"- Techniques : {sum(len(c['techniques']) for c in chars)}",
             f"- Sauvetages : {sum(len(c['rescues']) for c in chars)}",
             f"- Événements (décès, défections, départs, retours) : {sum(len(c['events']) for c in chars)}",
             "", "Les valeurs d'origine ne sont pas modifiées. Rien n'est écrit tant que l'import n'est pas validé.", "",
             "## Anomalies à examiner", ""]
    for name, items in result["anomalies"].items():
        lines.append(f"### {name}")
        lines += [f"- {a}" for a in items]
        lines.append("")
    if result["unrecognized"]:
        lines += ["## Passages non reconnus", ""] + [f"- {u}" for u in result["unrecognized"]] + [""]
    if result["skipped"]:
        lines += ["## Passages ignorés (titres, notes éditoriales)", ""] + [f"- {s}" for s in result["skipped"]] + [""]
    return "\n".join(lines)


def parse_file(path: Path) -> dict:
    paragraphs = paragraphs_from_pdf(path) if path.suffix.lower() == ".pdf" else paragraphs_from_text(path.read_text(encoding="utf-8"))
    p = Parser()
    p.feed(paragraphs)
    return p.finish()


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("source", type=Path, help="PDF ou fichier texte du Bingo Book")
    ap.add_argument("-o", "--output", type=Path, default=Path("bundle.json"))
    ap.add_argument("--report", type=Path, default=None, help="Rapport Markdown des anomalies")
    args = ap.parse_args(argv)
    result = parse_file(args.source)
    bundle = {"characters": result["characters"]}
    args.output.write_text(json.dumps(bundle, ensure_ascii=False, indent=2), encoding="utf-8")
    rep = report_md(result, bundle)
    if args.report:
        args.report.write_text(rep, encoding="utf-8")
    print(rep.split("## Anomalies")[0].strip(), file=sys.stderr)
    print(f"\nLot écrit dans {args.output}" + (f", rapport dans {args.report}" if args.report else ""), file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
