"""Tests de l'importeur sur l'extrait du Bingo Book : python3 -m unittest discover tools/bingo-importer"""
import unittest
from pathlib import Path

import bingo_import as bi

ROOT = Path(__file__).resolve().parents[2]


class ExtraitTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.result = bi.parse_file(ROOT / "seed" / "bingo-book-extrait.txt")
        cls.by = {c["displayName"]: c for c in cls.result["characters"]}

    def test_dix_fiches(self):
        self.assertEqual(10, len(self.by))
        self.assertEqual([], self.result["unrecognized"])

    def test_valeurs_recopiees_telles_quelles(self):
        edith = self.by["Edith Jackson"]
        apres = [s for s in edith["snapshots"] if s["date"]["label"] == "Après Manhattan"][0]
        self.assertEqual({"FOR": 140, "VIT": 145, "TEC": 135, "POU": 165, "END": 45}, apres["values"])

    def test_valeur_absente_non_remplacee_par_zero(self):
        mort = [s for s in self.by["Aidan Khan"]["snapshots"] if "Mort" in (s["date"]["label"] or "")]
        self.assertEqual([], mort)  # « Mort à Manhattan » n'a pas de statistiques : pas de relevé
        self.assertEqual("DECES", self.by["Aidan Khan"]["events"][0]["kind"])

    def test_plusieurs_prenoms(self):
        names = [n["value"] for n in self.by["Chris Rodriguez"]["names"] if n["kind"] == "PRENOM"]
        self.assertEqual(["Chris", "Christopher"], names)

    def test_chaine_de_rangs_datee_par_les_releves(self):
        ranks = [(r["code"], r["date"]["year"], r["date"]["label"]) for r in self.by["Connor Alatir"]["ranks"]]
        self.assertIn(("S+", 2007, "Bataille de Manhattan"), ranks)
        self.assertIn(("C", 2004, None), ranks)

    def test_parent_divin_propose_non_confirme(self):
        parent = [m for m in self.by["Aaron Poole"]["memberships"] if m["relationKind"] == "PARENT"][0]
        self.assertEqual(("Hermès", "PROVISOIRE"), (parent["organization"], parent["status"]))

    def test_defection_puis_retour(self):
        chris = self.by["Chris Rodriguez"]
        self.assertEqual(["DEFECTION", "RETOUR"], [e["kind"] for e in chris["events"]])
        luke = [m for m in chris["memberships"] if m["organization"] == "Forces de Luke"][0]
        self.assertEqual((2005, 2007), (luke["from"]["year"], luke["to"]["year"]))

    def test_contradictions_signalees_sans_correction(self):
        edith = self.result["anomalies"]["Edith Jackson"]
        self.assertTrue(any("Theos Kynigos" in a for a in edith))
        theos = [w for w in self.by["Edith Jackson"]["weapons"] if w["name"] == "Theos Kynigos"][0]
        self.assertEqual("A_VERIFIER", theos["status"])

    def test_acquisition_datee_d_un_pouvoir(self):
        achille = [p for p in self.by["Edith Jackson"]["powers"] if p["name"] == "Malédiction d'Achille"][0]
        self.assertEqual((2007, "Après le bain dans le Styx"), (achille["date"]["year"], achille["date"]["label"]))

    def test_sauveteur_au_prenom_abrege(self):
        rescuers = [r["rescuerName"] for r in self.by["Trent Dawson"]["rescues"]]
        self.assertEqual(["Edith", "William Solace"], rescuers)
        self.assertIn("Will Solace", [a["value"] for a in self.by["William Solace"]["aliases"]])

    def test_techniques_ultimes_et_categories(self):
        techs = {t["name"]: t for t in self.by["Edith Jackson"]["techniques"]}
        self.assertEqual("Techniques martiales", techs["Protée"]["category"])
        self.assertEqual(2008, techs["Thalassocratie"]["date"]["year"])
        self.assertTrue(next(t for t in self.by["Connor Alatir"]["techniques"] if t["name"] == "Cercueil d'Ariane")["ultimate"])


if __name__ == "__main__":
    unittest.main()
