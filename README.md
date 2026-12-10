# TP_Cloud

Ce dépôt contient deux choses :

- le **TP Cloud** (OVHcloud, Terraform) : `infra/`, `starter/`, `docs/`, `evaluation/` ;
- **LUM — Literary Universe Manager**, l'application du projet, qui tourne pour l'instant **en local uniquement**.

Le cahier des charges de LUM est dans [`app/README.md`](app/README.md) et son plan d'implémentation dans [`app/implementation/README.md`](app/implementation/README.md). Le prototype Go `projet/` est conservé comme référence fonctionnelle.

---

## LUM en local

### Ce qui tourne

| Composant | Rôle | Port local |
| --- | --- | --- |
| `services/catalog` (Java 21, Spring Boot) | Comptes, espaces de travail, univers, séries, livres, parties, chapitres et versions | 8081 |
| `services/characters` | Personnages, alias, rangs, relevés, Bingo Book, chronologie, apparitions, export | 8082 |
| `services/analysis` | Détection des personnages dans les chapitres, ambiguïtés, validation des mentions | 8083 |
| `frontend` (React, TypeScript, Tailwind, Vite) | Interface ; le proxy Vite reproduit l'Ingress (`/api/<service>`) | 5173 |
| PostgreSQL 16 (Docker) | Un schéma par service : `catalog`, `characters`, `analysis` | 55432 |
| RabbitMQ 3 (Docker, **développement uniquement**) | Événements entre services ; console sur http://localhost:15673 (lum / lum) | 5673 |

En hébergement, le broker sera un service managé : aucun broker n'est auto-hébergé dans le cloud (décision de cadrage). Le code n'utilise qu'AMQP, sans rien de propre à RabbitMQ.

### Prérequis

Docker, Java 21 ou plus récent, Maven 3.9 ou plus récent, Node 20 ou plus récent, Python 3.10 ou plus récent. PyMuPDF est nécessaire seulement pour importer un PDF (`pip install pymupdf`).

### Démarrer

Pas à pas, avec la liste des tests visuels : [`MODE-EMPLOI.md`](MODE-EMPLOI.md).

```sh
scripts/dev.sh start        # PostgreSQL + RabbitMQ, compile si besoin, lance les 3 services et le front
python3 tools/seed_demo.py  # crée l'espace de démonstration (une seule fois)
```

Ouvrir http://localhost:5173 et se connecter avec `demo@lum.local` / `demo-lum-2026`.

- `scripts/dev.sh status` : état des sondes de santé.
- `scripts/dev.sh stop` : arrête tout ; les données restent dans le volume Docker `pgdata`.
- `REBUILD=1 scripts/dev.sh start` : recompile les services. **Arrêtez-les d'abord** : recompiler un jar en cours d'exécution le casse.
- Journaux : `.run/<service>.log`.
- Tout effacer : `scripts/dev.sh stop && docker compose down -v`.

Les identifiants de développement (`lum` / `lum`) sont des valeurs jetables. La configuration passe entièrement par des variables d'environnement, avec des valeurs par défaut pour le local : `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `JWKS_URI`, `CHARACTERS_URL`, `PORT`, `JWT_ACCESS_MINUTES`.

### Données de démonstration

`tools/seed_demo.py` crée un compte de démonstration dont l'espace est marqué « démo », séparé de tout projet réel. Il y ajoute un univers, une série de 5 tomes, 10 personnages issus de [`seed/bingo-book-extrait.txt`](seed/bingo-book-extrait.txt) (fiches recopiées du Bingo Book) et 3 courts chapitres originaux ([`seed/chapitres/`](seed/chapitres)). L'import passe d'abord en aperçu ; le rapport d'anomalies est écrit dans `seed/rapport-import.md`.

Pour charger le Bingo Book complet (PDF) dans un nouvel espace de démonstration :

```sh
python3 tools/bingo-importer/bingo_import.py "Bingo Book.pdf" -o bundle.json --report rapport.md   # aperçu hors ligne
python3 tools/seed_demo.py --source "Bingo Book.pdf" --email autre@lum.local                       # import réel
```

Le PDF fait foi : l'importeur ne corrige rien. Il signale les points à trancher, par exemple les deux dates d'acquisition de Theos Kynigos, ou le rang X d'Edith noté en 2007 dans un relevé et en 2008 dans la chaîne de rangs. Ces informations sont importées avec le statut « à vérifier ».

### Parcours principal (à rejouer)

1. **Bibliothèque** : l'univers, la série et ses tomes ; chaque tome affiche ses parties, ses chapitres et son nombre de mots, tous calculés.
2. **Tome 2 → « La relève »** : les noms détectés sont soulignés. « Alatir » est surligné en orange : le nom est partagé par Connor et Travis, et il n'est attribué que sur votre choix.
3. **« Confirmer les occurrences non ambiguës »**, puis survol de « Connor » : l'infobulle donne son état **à la date du chapitre** (2005 : 13 ans, Hermès, chef de bungalow, rang B).
4. **Personnages → Edith Jackson** : le Bingo Book en 14 rubriques dans l'ordre normalisé. Saisir **2005** dans « Consulter à la date » : Theos Kynigos et la malédiction d'Achille disparaissent, et le rang affiché est A.
5. **Onglet Statistiques** : évolution des relevés (valeurs au-delà de 100 acceptées), moyennes annuelles, meilleur relevé de chaque année, maximums par caractéristique.
6. **Rangs et statistiques** : l'échelle par défaut va de D- à X. On peut ajouter un rang entre deux autres, renommer ou supprimer un rang, et fixer ou retirer un plafond de statistiques.
7. **Bibliothèque → « Exporter le Bingo Book »** : fichier Markdown trié par prénom.

### Tests

```sh
(cd services && mvn test)                                  # 13 tests : normalisation, détection, ambiguïtés, moyenne, rangs, alias
python3 -m unittest discover -s tools/bingo-importer       # 11 tests de l'importeur sur l'extrait
(cd frontend && npm run build)                             # typage + build
(cd tests/e2e && npm install && npm test)                  # parcours principal dans Chrome (services lancés, démo chargée)
```

Le test de bout en bout utilise `puppeteer-core` avec le Chrome installé (variable `CHROME_PATH`) et écrit ses captures dans `tests/e2e/captures/`.

### Pannes simulées (comportement dégradé)

| Panne | Comment la provoquer | Comportement observé |
| --- | --- | --- |
| Service d'analyse arrêté | arrêter `analysis` (`kill $(cat .run/analysis.pid)`) | L'import répond 202, le chapitre reste « Analyse en attente » et le texte reste lisible ; le message attend dans la file durable `analysis.chapter-versions` et il est traité au redémarrage. |
| Broker arrêté | `docker compose stop rabbitmq` | L'import est accepté et l'événement reste dans l'outbox (`lum_outbox_pending` vaut 1 sur `/actuator/prometheus`) ; il est republié automatiquement au retour du broker. |
| Message en échec | erreur dans un consommateur | 3 tentatives avec délai croissant, puis file de lettres mortes `lum.dlq`. |

### Architecture en bref

- **Données** : chaque service n'accède qu'à son schéma. Les références entre services sont des identifiants, sans clé étrangère croisée. Migrations Flyway au démarrage.
- **Événements** (outbox transactionnelle, consommateurs idempotents) :
  - `catalog` publie `ChapterVersionCreated`, consommé par `analysis` ;
  - `analysis` publie `MentionsDetected`, consommé par `catalog` (statut du chapitre) ;
  - `analysis` publie `MentionConfirmed`, consommé par `characters` (registre des apparitions) ;
  - `characters` publie `CharacterDictionaryChanged`, consommé par `analysis` (copie locale des alias).
- **Sécurité** : mots de passe hachés en Argon2id. Jetons JWT RS256 émis par `catalog` et vérifiés par les autres services avec sa clé publique (`/api/catalog/.well-known/jwks.json`). Isolation par l'en-tête `X-Workspace-Id`, vérifié contre le jeton : un espace étranger renvoie 404. Rôles propriétaire, auteur et lecteur ; 5 échecs de connexion bloquent le compte pendant 60 s.
- **Modèle** :
  - un personnage unique, rattaché à plusieurs livres ; plusieurs prénoms possibles ;
  - alias générés à partir des noms, plus des alias manuels ;
  - dates narratives partielles (année + moment), jamais de jour inventé ;
  - échelle de rangs configurable (positions décimales, insertion entre deux rangs) ;
  - statistiques sans plafond par défaut ; une valeur inconnue n'est jamais 0 et la moyenne n'est calculée que si les 5 valeurs sont connues ;
  - mentions (texte) distinctes des apparitions (récit) ;
  - statut de validation sur chaque fait.
- **Documentation de l'API** : `/swagger-ui.html` sur chaque service (par exemple http://localhost:8082/swagger-ui.html).

### Écarts avec le plan et limites connues

- L'importeur du Bingo Book est en Python (PyMuPDF) plutôt qu'en Java : c'est un outil, pas un service.
- La détection cherche chaque alias normalisé dans le texte, sans automate Aho-Corasick. C'est suffisant pour quelques centaines d'alias par chapitre.
- Pas encore faits :
  - mode lecteur (révélation par chapitre) ;
  - relations et graphe relationnel, psychologie, secrets, intrigues, lieux ;
  - import DOCX, PDF ou EPUB de chapitres ;
  - invitations, vérification d'e-mail, réinitialisation de mot de passe ;
  - export PDF ;
  - détection des personnages inconnus ;
  - règles de continuité.
- La clé de signature JWT est générée à chaque démarrage de `catalog` : redémarrer `catalog` déconnecte les utilisateurs (le front renvoie vers la connexion). En hébergement, elle viendra d'un secret.
- Pas encore de Dockerfiles, de chart Helm ni de pipeline : ces éléments arriveront avec l'hébergement.
