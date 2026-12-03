# Fiche sujet (J1, à faire valider par l'enseignant)

> Une page maximum, à remplir pendant le TP de la J1, puis à placer dans votre dépôt sous `docs/fiche-sujet.md`.
> C'est une **première intuition** de découpage, pas encore une conception : elle sera confrontée au cours, et argumentée dans un ADR, en J2. Gardez cette version initiale telle quelle : l'écart avec votre ADR fait partie du recul attendu.

**Groupe :** ____  **Membres :** ______________________________

## 1. Contexte

En 3 à 5 lignes : quel problème, pour qui ? Si le sujet s'inspire de votre entreprise, anonymisez-le.

## 2. Acteurs

| Acteur | Ce qu'il fait dans le système |
| --- | --- |
| | |

## 3. Parcours principal (celui que l'enseignant rejouera)

1. …
2. …
3. …

## 4. Services envisagés (au moins 3, provisoire)

| Service | Rôle (une ligne) | Données qu'il possède |
| --- | --- | --- |
| | | |
| | | |
| | | |

## 5. Échange asynchrone envisagé (au moins un)

Producteur → événement → consommateur(s), et pourquoi cet échange n'est pas synchrone :

## 6. Données

- Nature des données manipulées : …
- [ ] Données **synthétiques** ou anonymisées uniquement

## 7. Composant IA (facultatif, valorisé jusqu'à +1)

Quel modèle, pour quelle tâche ? Que fait l'application si le modèle ne répond pas ?

## 8. Stack envisagée

Back-end Java (Spring Boot, Quarkus…) imposé. Front, base de données et broker :

---

### Validation enseignant

| Vérification | OK |
| --- | --- |
| Au moins 3 services avec de la logique métier et de la persistance (CDC-01) | ☐ |
| Au moins un échange asynchrone plausible (CDC-02) | ☐ |
| Parcours principal réaliste, rejouable en quelques minutes | ☐ |
| Aucune donnée réelle | ☐ |
| Taille compatible avec les 4 journées | ☐ |

Décision : ☐ validé  ☐ validé avec réserves : ________________  ☐ à revoir
