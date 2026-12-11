# LUM : plan d'implémentation (version adaptée au TP)

Ce document transforme le cahier des charges de Literary Universe Manager ([`../README.md`](../README.md)) en un plan réalisable dans le cadre du TP (4 journées, 15 exigences CDC-01 à CDC-15). Il ne contient pas de code. Il fixe le périmètre, l'architecture, les contrats, la plateforme et l'ordre de réalisation.

Sources lues : cahier des charges LUM, `evaluation/cahier-des-charges.md`, `evaluation/fiche-sujet.md`, `evaluation/enonce-J1.md`, `evaluation/dossier-hebergement.md`, `evaluation/checklist-rendu-final.md`, le `infra/` existant, le prototype Go `projet/` et le PDF « Bingo Book » (147 pages, environ 150 fiches).

> **État (10/12/2026)** : le MVP tourne en local. Lancement, tests et limites connues : voir le [README racine](../../README.md#lum-en-local). Écarts avec ce plan : détection par recherche d'alias normalisés plutôt qu'Aho-Corasick, RabbitMQ en local uniquement. Mode lecteur, relations, secrets, intrigues et exports PDF ne sont pas encore faits. L'importeur de Bingo Book (§10) est abandonné. Le suivi à jour de ce qui est fait ou non se trouve dans le README racine.

## Décisions de cadrage (mises à jour)

Elles priment sur le reste du document en cas de contradiction.

1. **Priorité au TP de base.** LUM n'est développé que dans la mesure où une version réduite reste adaptable au TP. Rien de LUM n'est lancé avant la fin de la J1.
2. **Local d'abord.** Tout tourne en local (Docker Compose, puis un cluster Kubernetes local type kind/k3d pour tester Helm et Argo CD sans payer). L'hébergement OVHcloud vient plus tard.
3. **Coûts minimaux.** Pas de ressource cloud allumée sans besoin ; teardown systématique ; plus petites tailles possibles.
4. **Langage.** Java n'est pas obligatoire pour tous les services. Java/Spring Boot reste le défaut pour `catalog` (back-end principal) ; `analysis` et `characters` peuvent changer de langage si c'est plus simple, à condition de le confirmer avec l'enseignant.
5. **Pas de broker auto-hébergé dans le cloud.** En local, un broker dans `compose.yaml` est autorisé (c'est un outil de développement). Pour l'hébergement, voir §3.4.
6. **Le Bingo Book PDF fait foi.** Les exemples du cahier des charges (rangs, dates, scénarios) sont des exemples ; en cas de divergence, on suit le PDF.
7. **Rangs** : échelle par défaut D → X avec crans intermédiaires (D-, D, D+, C-, …), modifiable par l'utilisateur (§4).
8. **Plusieurs prénoms** autorisés par personnage (§4).

---

## 1. Verdict

### 1.1 Réponse courte

Le cahier des charges LUM **ne répond pas au TP tel quel**, mais le sujet convient très bien **une fois réduit et adapté**. Trois écarts sont à traiter :

| Écart | Détail | Décision proposée |
| --- | --- | --- |
| Langage | La fiche sujet impose un **back-end Java** (Spring Boot, Quarkus…). Le CDC LUM propose Python/FastAPI, et le prototype `projet/` est en Go. | Java/Spring Boot au moins pour `catalog`. Les autres services peuvent changer si l'enseignant l'accepte (§15). Le prototype Go sert de référence fonctionnelle. |
| Plateforme | Le CDC LUM s'arrête à Docker Compose. Le TP exige MKS, Helm, registry privé, GitOps, pipeline CI/CD, métriques/logs/alerte, panne simulée, PRA, coûts (CDC-05 à CDC-14). | Section 9 : tout est ajouté. Docker Compose ne sert qu'au développement local. |
| Taille | Le CDC décrit environ 75 tables, 60 endpoints et 10 phases. Le TP laisse 3 journées après la J1 (J2 conception, J3 déploiement, J4 exploitation). | Un **MVP vertical** (§2) qui garde l'esprit du CDC (identité unique des personnages, temporalité, mention ≠ apparition, statistiques non plafonnées) et coupe le reste. |

Ce qui est déjà bien aligné : le sujet est rejouable en quelques minutes (importer un chapitre, voir les noms s'annoter, ouvrir un Bingo Book), il y a un échange asynchrone naturel (analyse d'un chapitre), les données sont fictives, et le prototype `projet/README.md` annonce déjà un découpage Bibliothèque / Analyse / Index.

### 1.2 Conformité aux 15 exigences du TP

| Réf. | Comment le projet adapté la satisfait | Preuve | Quand |
| --- | --- | --- | --- |
| CDC-01 | 3 services métier avec base propre : `catalog`, `characters`, `analysis`, plus un front statique (§3) | ADR 0001 + C4 niveaux 1 et 2 | J2 |
| CDC-02 | Trois flux asynchrones via RabbitMQ (§3.4), dont `ChapterVersionCreated` → analyse | Logs corrélés + test d'intégration Testcontainers | J2 |
| CDC-03 | Config par variables d'environnement, logs JSON sur stdout, secrets hors dépôt (Sealed Secrets) | Scan `gitleaks` en CI | J2 à J3 |
| CDC-04 | Actuator `/actuator/health/liveness` et `/readiness` sur chaque service ; sondes dans le chart | Manifests rendus par `helm template` | J3 |
| CDC-05 | Terraform : réseau, MKS, registry, PostgreSQL managé, S3 ; état distant (déjà en place en J1) | `apply` puis `destroy` dans le README | J1 à J3 |
| CDC-06 | PostgreSQL managé et registry managé, S3 pour les manuscrits originaux ; broker managé (pas d'auto-hébergement, §3.4) | ADR « managé ou auto-hébergé » | J3 |
| CDC-07 | Un chart Helm parapluie `lum`, images dans le registry privé | `deploy/helm/lum` | J3 |
| CDC-08 | Requests/limits partout, HPA sur `analysis`, Ingress, test de charge k6 | Manifests + rapport k6 | J3 à J4 |
| CDC-09 | Argo CD synchronise `deploy/` depuis Git ; la CI ne fait que committer le tag d'image | Historique Git + journal Argo CD | J3 |
| CDC-10 | Pipeline : build, tests, qualité, scan d'image, publication, déploiement GitOps | Pipeline vert + rapports | J3 |
| CDC-11 | Prometheus + Grafana + Loki ; tableau de bord et alerte versionnés | `observability/` + capture | J4 |
| CDC-12 | Panne de `analysis` ou du broker : l'import reste accepté, l'analyse est différée (§9.7) | Runbook + traces | J4 |
| CDC-13 | Tableau de coûts avec source et date, procédure de teardown | `docs/couts.md` | J1 à J4 |
| CDC-14 | README, runbook, PRA avec une restauration testée | `docs/` | J4 |
| CDC-15 | Journal d'usage IA tenu au fil de l'eau | `docs/journal-ia.md` | continu |

Le composant IA (bonus jusqu'à +1) n'est **pas dans le MVP**. Voir §14.

### 1.3 Ambiguïtés du CDC LUM et décisions prises

Le §32 du CDC demande de les identifier avant de coder. Ces décisions se retrouvent dans les ADR.

| # | Question | Décision |
| --- | --- | --- |
| 1 | Un livre indépendant n'a ni univers ni série, mais doit être rattaché à un espace de travail. | `books.workspace_id NOT NULL`, `universe_id` et `series_id` nullables. |
| 2 | Connor est mentionné dans un tome d'un autre univers sans perdre son univers d'origine. | `characters.origin_universe_id` fixe l'origine. `character_books.link_type` vaut `MEMBER` ou `MENTIONED`. |
| 3 | Dates partielles (« Début d'été 2007 », « Après le 19 juillet »), ordre relatif entre relevés d'une même année. | Table `narrative_dates` avec précision, bornes `earliest_key` / `latest_key` et rang `ordinal` dans un calendrier. Jamais de date exacte inventée. |
| 4 | Le CDC liste D à X, le PDF utilise aussi A+ (et S+). Les rangs sont en réalité une échelle quasi infinie. | Échelle par défaut : lettres D, C, B, A, S, X avec crans `-`, neutre, `+` intercalés (D-, D, D+, C-, …). Chaque rang est une ligne de `ranks` avec une position décimale ; l'utilisateur peut en ajouter, renommer, réordonner ou remplacer toute l'échelle. Pas d'énumération dans le code. |
| 4 bis | Un personnage peut avoir plusieurs prénoms. | Table `character_names` (type, valeur, ordre) au lieu de colonnes `prénom/nom`. Le nom affiché et les alias en sont dérivés. |
| 5 | Valeurs de statistiques supérieures à 100 (Edith : jusqu'à 165). | Les bornes sont dans le système de classification (`min_value`, `max_value` nullable). Aucun `CHECK <= 100` global. |
| 6 | Donnée inconnue ≠ 0. | Valeurs dans `stat_values` : une valeur inconnue **n'a pas de ligne**. La moyenne n'est calculée que si les 5 valeurs sont connues, sinon `null`. |
| 7 | Âge calculé, mais le PDF donne l'âge au relevé, pas la date de naissance. | `characters.birth_year` nullable et `age_stated` sur le relevé. Âge affiché = calculé si possible, sinon déclaré, marqué comme tel. |
| 8 | Mention (texte) vs apparition (narration). | Deux entités dans deux services : `mention_occurrences` (`analysis`), `character_appearances` (`characters`, créées à la validation). |
| 9 | Qui possède les événements (Manhattan, Labyrinthe) ? | `characters` (chronologie + Bingo Book). `catalog` ne stocke qu'une référence `event_id`. |
| 10 | Spoilers : mode auteur, chronologique, lecteur. | Paramètres `view_mode` et `as_of` sur toutes les lectures du Bingo Book. Mode lecteur = MVP « should » (§2). |
| 11 | Statut de validation (confirmé, provisoire, hypothèse…). | Colonne `validation_status` commune sur les faits (rangs, relevés, apparitions, parent divin). |

### 1.4 Particularités du PDF

Le PDF fait foi : on ne « corrige » rien par rapport au cahier. L'importeur (§10) signale simplement les points ambigus à l'intérieur du PDF, sans les modifier.

- **Parent divin « proposé »** (Aaron Poole, Aidan Khan…) contre « confirmé » : à traduire en `validation_status = PROVISOIRE` sur le lien de filiation.
- **Rangs avec « + »** (A+, S+) : simples crans de l'échelle par défaut, pas des anomalies.
- **Bungalow « Hermès, indéterminé »** : le bungalow Hermès accueille les enfants non reconnus. L'appartenance est `Hermès` et le parent divin est une proposition séparée.
- **Edith Jackson, Theos Kynigos** : dans le PDF lui-même, l'en-tête dit « après 2007 » et la ligne « Bataille du Labyrinthe 2006 » parle d'une acquisition « aux alentours de la bataille ». Le scénario 9 du CDC n'est qu'un exemple : on garde les deux informations du PDF, statut `À VÉRIFIER`, à trancher par l'auteur.
- **Edith Jackson, rang X** : l'en-tête dit « X en 2008 », mais la ligne « Après Manhattan 2007 » porte déjà `Rang : X`.
- **Doublons de nom** : « Elliot Marsh » porte une remarque de continuité sur un homonyme possible. « Chris Rodriguez (Christopher Rodriguez) » est un alias. Il y a plusieurs « Nina », « Noah », « Marcus », « Derek », « Sophie », « Riley », « Victor », « Owen », « Michael », « Jordan », « Ethan » : excellents cas pour les alias ambigus.
- **Lignes sans rang** : beaucoup de relevés n'indiquent pas le rang. Il se déduit de l'historique de rangs, il n'est pas recopié.
- **Étiquettes « (fiction) » et « Proposition narrative »** : statut `HYPOTHESE`, pas `CONFIRME`.
- **Lignes sans statistiques** (« Rôle proposé… » seul, décès, « 2006–2008 aucune apparition ») : un événement sans relevé est légitime.
- **Personnages sans dates de commandement** (« dates à confirmer ») : `command_positions` accepte des bornes nulles avec `validation_status = A_VERIFIER`.

---

## 2. Périmètre du MVP

Principe : un **parcours vertical complet** (de l'import d'un chapitre jusqu'à la fiche Bingo Book datée), plutôt que beaucoup de pages vides.

### 2.1 Parcours principal (celui que l'enseignant rejoue)

1. L'utilisateur se connecte (compte de démonstration), ouvre l'espace « Démo ».
2. Il ouvre la série de démonstration, ses personnages (issus du PDF) et leurs alias.
3. Il importe le texte d'un chapitre : l'API répond `202`, le statut du chapitre passe de `ANALYSE_EN_ATTENTE` à `ANALYSE_TERMINEE`.
4. Dans le lecteur, les noms détectés sont soulignés. « Alatir » est signalé comme ambigu (Connor ou Travis). L'utilisateur valide ou rejette.
5. Au survol de « Connor », une infobulle donne l'âge, le bungalow, le rang **à la date du chapitre**, le parent divin.
6. Il ouvre le Bingo Book de Connor : 14 rubriques dans l'ordre, chaîne de rangs, relevés 2007 triés, moyennes, graphique.
7. Il bascule en mode chronologique à 2005 : Theos Kynigos et la malédiction d'Achille d'Edith disparaissent.

### 2.2 Priorisation

| Priorité | Contenu | Sections du CDC | Scénarios CDC |
| --- | --- | --- | --- |
| **Doit** | Comptes + JWT, espaces de travail isolés, rôles propriétaire/auteur/lecteur | 3, 27 | 11 |
| **Doit** | Univers, séries, livres, parties, chapitres, versions, import TXT/Markdown | 4, 10 | 1, 3 |
| **Doit** | Personnages uniques, alias, rattachement livres/séries | 6 | 2 |
| **Doit** | Détection, ambiguïtés, validation, mentions, apparitions | 11, 13 | 4, 5 |
| **Doit** | Organisations et appartenances, rangs et historique, relevés FOR/VIT/TEC/POU/END, moyenne, > 100 | 7.2, 7.4 à 7.6 | 7, 8 |
| **Doit** | Dates narratives, événements, consultation à une date (`as_of`) | 14, 15 | 9 |
| **Doit** | Fiche Bingo Book (14 rubriques) et lecteur annoté avec infobulle | 7.1, 12 | |
| **Devrait** | Armes + possession, pouvoirs, techniques (tables d'association) | 7.7 à 7.9 | |
| **Devrait** | Relations dirigées avec relevés ATT/CON/RES/LOY/TEN/AMO/DEP/COM | 9.1 à 9.5 | 6 |
| **Devrait** | Import d'une nouvelle version et réassociation des annotations | 10.4, 12.4 | 10 |
| **Devrait** | Export du Bingo Book d'une série en Markdown, ordre alphabétique par prénom | 25 | 12 |
| **Devrait** | Mode lecteur (révélation par chapitre) | 15.3 | |
| **Pourrait** | Blessures, sauvetages, commandement (le PDF en regorge), 3 règles de continuité | 7.3, 7.10, 7.11, 20 | |
| **Pourrait** | Export PDF, import DOCX | 10.1, 25 | |
| **Non retenu** | Invitations, vérification e-mail, réinitialisation de mot de passe, EPUB/PDF/OCR, XLSX, psychologie, graphe interactif, intrigues, secrets, lieux, IA, recherche avancée, mobile, charge 1 M d'occurrences | 3, 8, 9.7, 16 à 19, 11.4, 28 | |

Les « Devrait » passent en « Doit » seulement si les « Doit » sont verts à la fin de la J3.

---

## 3. Architecture

### 3.1 Vue d'ensemble (C4 niveau 2)

```mermaid
flowchart LR
  U[Utilisateur] -->|HTTPS| ING[Ingress NGINX]
  ING -->|/| FE[frontend : nginx + React]
  ING -->|/api/catalog| CAT[catalog-service]
  ING -->|/api/characters| CHR[characters-service]
  ING -->|/api/analysis| ANA[analysis-service]
  CAT --> DBC[(PostgreSQL schema catalog)]
  CHR --> DBH[(PostgreSQL schema characters)]
  ANA --> DBA[(PostgreSQL schema analysis)]
  CAT --> S3[(S3 : manuscrits originaux)]
  CAT -- ChapterVersionCreated --> MQ{{RabbitMQ}}
  MQ --> ANA
  ANA -- MentionsDetected --> MQ
  MQ --> CAT
  CHR -- CharacterDictionaryChanged --> MQ
  MQ --> ANA
  CAT -. REST + circuit breaker .-> CHR
```

### 3.2 Responsabilités et données

Chaque service possède ses tables et n'accède jamais à la base d'un autre. Un schéma PostgreSQL par service dans une même instance managée pour le TP ; trois instances en « production » (à écrire dans l'ADR).

| Service | Responsabilité | Tables principales (MVP) |
| --- | --- | --- |
| `catalog` | Utilisateurs, espaces de travail, univers, séries, livres, parties, chapitres, versions, blocs de texte, fichiers originaux, outbox | `users`, `workspaces`, `workspace_members`, `universes`, `series`, `books`, `parts`, `chapters`, `chapter_versions`, `chapter_blocks`, `chapter_files`, `outbox` |
| `characters` | Identité des personnages, alias, organisations, rangs, relevés, événements, apparitions, vue Bingo Book | `characters`, `character_aliases`, `character_books`, `organizations`, `organization_memberships`, `ranking_systems`, `ranks`, `character_rank_history`, `stat_systems`, `stat_indicators`, `stat_snapshots`, `stat_values`, `narrative_dates`, `events`, `event_participants`, `character_appearances`, `weapons`, `weapon_ownership`, `powers`, `character_powers`, `techniques` + tables d'association, `outbox` |
| `analysis` | Détection des noms, scoring, ambiguïtés, annotations | `dictionary_entries` (copie locale des alias), `analysis_runs`, `detection_candidates`, `mention_occurrences`, `processed_messages` |
| `frontend` | Interface (React + TypeScript + Tailwind, servie par nginx) | aucune |

Le front est statique : il n'est pas un « service métier » au sens CDC-01, il n'est pas compté dans les 3.

Pourquoi ce découpage (argument pour l'ADR 0001) : `analysis` a un profil de charge différent (CPU, rafales à l'import, scale horizontal), `characters` porte le gros du modèle de données et change pour d'autres raisons que le texte, `catalog` est le point d'entrée d'écriture et d'authentification. Chaque frontière correspond à un propriétaire de données distinct.

### 3.3 Appels synchrones

| De → vers | Pourquoi | Résilience |
| --- | --- | --- |
| front → les trois APIs (via Ingress) | Lecture et écriture | Timeout côté nginx |
| `catalog` → `characters` | Remplir les sélecteurs (point de vue d'un chapitre) | Resilience4j : timeout 2 s, 1 retry, circuit breaker, repli sur la dernière liste en cache |
| `characters` → `catalog` | Titre du chapitre dans un registre d'apparitions | Idem. Repli : l'identifiant seul |

Règle : jamais de jointure entre bases, jamais d'appel synchrone dans une chaîne de plus de deux services.

### 3.4 Événements (RabbitMQ)

Format : JSON, enveloppe `{ eventId (UUID), type, occurredAt, workspaceId, schemaVersion, payload }`. Contrat décrit en JSON Schema dans `contracts/events/` et vérifié en CI.

| Événement | Producteur | Consommateur | Contenu utile | Effet |
| --- | --- | --- | --- | --- |
| `ChapterVersionCreated` | `catalog` (outbox) | `analysis` | `chapterId`, `versionId`, `bookId`, `seriesId?` | Lance l'analyse, crée un `analysis_run` |
| `MentionsDetected` | `analysis` | `catalog`, `characters` | `chapterId`, `versionId`, `runId`, `candidatesCount`, `ambiguousCount` | `catalog` passe le statut du chapitre à `ANALYSE_TERMINEE` ; `characters` prépare les apparitions suggérées |
| `CharacterDictionaryChanged` | `characters` (outbox) | `analysis` | `characterId`, alias ajoutés/retirés/désambiguïsés | Met à jour `dictionary_entries`, propose une ré-analyse |
| `MentionConfirmed` (devrait) | `analysis` | `characters` | `chapterId`, `characterId`, `count` | Crée ou met à jour `character_appearances` |

Garanties :

- **Outbox transactionnel** : l'événement est écrit dans la même transaction que la donnée, un publieur le pousse ensuite. Un broker en panne ne fait pas perdre l'import.
- **Livraison au moins une fois** : chaque consommateur est idempotent (table `processed_messages` par `eventId`).
- **Reprise** : file de retry avec délai croissant, puis `dead-letter queue` visible dans Grafana. Un endpoint d'administration republie tous les événements d'une version (reconstruction de `analysis` depuis `catalog`).

Choix du broker, avec la contrainte « pas de broker auto-hébergé » :

- **Local** : RabbitMQ (ou équivalent) dans `compose.yaml`, uniquement pour le développement.
- **Hébergé** : un broker **managé**, à choisir dans le catalogue OVHcloud (disponibilité et prix à relever avec date). Le code utilise une interface de publication/consommation indépendante du broker, pour changer sans réécrire.
- **Repli sans coût** si aucun broker managé n'est abordable : file dans PostgreSQL (table d'outbox lue avec `FOR UPDATE SKIP LOCKED`). Cela reste un échange asynchrone avec reprise, mais ce n'est pas une « file de messages » au sens strict de CDC-02 : **à faire valider par l'enseignant** avant de s'y engager.

---

## 4. Modèle de données (extraits normatifs)

Tout le reste suit les règles du CDC §22.8 : UUID, clés étrangères, unicité sur les associations, suppression logique (`deleted_at`), `created_at/updated_at`, `workspace_id` sur toute ligne métier. Migrations : **Flyway** (équivalent d'Alembic), une arborescence par service.

```sql
-- Dates narratives : jamais de date exacte inventée
CREATE TYPE date_precision AS ENUM ('EXACT','MOIS','SAISON','ANNEE','PERIODE','INCONNU');
CREATE TABLE narrative_dates (
  id           uuid PRIMARY KEY,
  calendar_id  uuid NOT NULL,                 -- calendrier fictif possible
  year         int,  month smallint,  day smallint,
  precision    date_precision NOT NULL,
  label        text,                           -- « Début d'été », « Après Manhattan »
  earliest_key int,                            -- ex. 20070601
  latest_key   int,
  ordinal      int,                            -- ordre explicite dans l'année (le relatif)
  CHECK (precision = 'INCONNU' OR year IS NOT NULL)
);

-- Noms : plusieurs prénoms possibles
CREATE TABLE character_names (
  id uuid PRIMARY KEY, character_id uuid NOT NULL REFERENCES characters,
  kind text NOT NULL,                          -- PRENOM, NOM, DEUXIEME_PRENOM…
  value text NOT NULL, position int NOT NULL,
  UNIQUE (character_id, kind, position)
);

-- Échelle de rangs : défaut D- … X, entièrement modifiable
CREATE TABLE ranking_systems (
  id uuid PRIMARY KEY, universe_id uuid, name text NOT NULL, is_default boolean NOT NULL DEFAULT false
);
CREATE TABLE ranks (
  id uuid PRIMARY KEY, ranking_system_id uuid NOT NULL REFERENCES ranking_systems,
  code text NOT NULL,                          -- « D- », « A+ », « S », « X », ou libre
  position numeric NOT NULL,                   -- décimal : on insère entre deux rangs sans renuméroter
  description text,
  UNIQUE (ranking_system_id, code), UNIQUE (ranking_system_id, position)
);
-- Génération de l'échelle par défaut : pour chaque lettre de [D, C, B, A, S] créer lettre-, lettre, lettre+,
-- puis X. L'utilisateur peut tout modifier ; une migration n'écrase jamais une échelle personnalisée.
CREATE TABLE character_rank_history (
  id uuid PRIMARY KEY, character_id uuid NOT NULL REFERENCES characters,
  rank_id uuid NOT NULL REFERENCES ranks,
  effective_date_id uuid NOT NULL REFERENCES narrative_dates,
  event_id uuid REFERENCES events, validation_status validation_status NOT NULL,
  source_chapter_id uuid, comment text
);

-- Relevés : indicateurs configurables, valeur inconnue = pas de ligne
CREATE TABLE stat_systems (
  id uuid PRIMARY KEY, universe_id uuid, name text NOT NULL,
  min_value numeric NOT NULL DEFAULT 0, max_value numeric   -- NULL = pas de plafond
);
CREATE TABLE stat_indicators (
  id uuid PRIMARY KEY, stat_system_id uuid NOT NULL REFERENCES stat_systems,
  code text NOT NULL, label text NOT NULL, position int NOT NULL,
  UNIQUE (stat_system_id, code)
);
CREATE TABLE stat_snapshots (
  id uuid PRIMARY KEY, character_id uuid NOT NULL REFERENCES characters,
  stat_system_id uuid NOT NULL REFERENCES stat_systems,
  narrative_date_id uuid NOT NULL REFERENCES narrative_dates,
  event_id uuid REFERENCES events, age_stated smallint,
  observed_rank_id uuid REFERENCES ranks,           -- rang noté dans la source, informatif
  physical_state text, role_in_event text, source_comment text,
  validation_status validation_status NOT NULL, source_chapter_id uuid
);
CREATE TABLE stat_values (
  snapshot_id uuid NOT NULL REFERENCES stat_snapshots,
  indicator_id uuid NOT NULL REFERENCES stat_indicators,
  value numeric NOT NULL,                           -- bornes vérifiées par le service + trigger
  PRIMARY KEY (snapshot_id, indicator_id)
);
-- Moyenne : calculée en lecture, seulement si tous les indicateurs du système ont une valeur.

-- Alias : sert la recherche et la détection
CREATE TABLE character_aliases (
  id uuid PRIMARY KEY, character_id uuid NOT NULL REFERENCES characters,
  value text NOT NULL, normalized_value text NOT NULL,
  category text NOT NULL,                           -- PRENOM, NOM, SURNOM, CODE, TITRE…
  language text, valid_from_date_id uuid, valid_to_date_id uuid,
  is_active boolean NOT NULL DEFAULT true,
  UNIQUE (character_id, normalized_value)
);
-- « Ambigu » n'est pas stocké : c'est une propriété calculée (même normalized_value, ≥ 2 personnages).
CREATE INDEX ON character_aliases (workspace_id, normalized_value);

-- Détection (service analysis)
CREATE TABLE detection_candidates (
  id uuid PRIMARY KEY, run_id uuid NOT NULL, chapter_id uuid NOT NULL, version_id uuid NOT NULL,
  block_id uuid NOT NULL, start_offset int NOT NULL, end_offset int NOT NULL,
  quote text NOT NULL, prefix text, suffix text,       -- ancre textuelle, ne dépend pas que des positions
  matched_alias text NOT NULL, confidence numeric(4,3) NOT NULL,
  status text NOT NULL,                                -- SUGGERE, CONFIRME, REJETE, A_REVOIR
  resolved_character_id uuid, origin text NOT NULL DEFAULT 'REGLES'
);
CREATE TABLE candidate_options (                       -- les personnages possibles d'une occurrence ambiguë
  candidate_id uuid REFERENCES detection_candidates, character_id uuid, score numeric(4,3),
  PRIMARY KEY (candidate_id, character_id)
);
```

Choix notables :

- Le contenu d'une version de chapitre est stocké en **blocs** (`chapter_blocks`, un paragraphe par ligne, avec empreinte). Cela donne des identifiants de bloc stables pour les ancres, sans JSON.
- Le fichier original (S3) est séparé du texte extrait. La base contient clé S3, taille, empreinte SHA-256, propriétaire, version.
- `validation_status` est un type énuméré : `CONFIRME, PROVISOIRE, HYPOTHESE, SUGGESTION_IA, A_VERIFIER, REJETE, INCONNU` (CDC §21).
- Aucun JSONB pour remplacer une relation (CDC §2.3).

---

## 5. Contrats d'API

REST, OpenAPI généré par springdoc (`/v3/api-docs`), préfixe `/api/<service>`. Les routes du CDC §23 sont conservées : seul le préfixe de service s'ajoute à l'Ingress. Pagination serveur (`page`, `size`) et filtres `?universe_id`, `?series_id`, `?book_id`, `?as_of`, `?chapter_id`, `?view_mode=author|chronological|reader`.

| Service | MVP | Routes (extraits) |
| --- | --- | --- |
| `catalog` | doit | `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `GET /auth/me`, `GET/POST /universes`, `GET /series/{id}`, `GET /books/{id}`, `GET /books/{id}/parts`, `GET /books/{id}/chapters`, `POST /chapters/import`, `GET/PATCH /chapters/{id}`, `GET /chapters/{id}/versions`, `GET /books/{id}/manuscript` |
| `characters` | doit | `GET/POST /characters`, `GET/PATCH/DELETE /characters/{id}`, `GET /characters/{id}/bingo-book?as_of=&view_mode=`, `GET /characters/{id}/statistics`, `GET /characters/{id}/appearances`, `GET /characters/{id}/timeline`, `POST /characters/{id}/aliases`, `GET /events`, `GET /timeline`, `GET /series/{id}/characters`, `GET /books/{id}/characters`, `GET /series/{id}/bingo-book/export?format=md` |
| `characters` | devrait | `GET /characters/{id}/weapons`, `/powers`, `/techniques`, `GET/POST /relationships`, `POST /relationships/{id}/snapshots` |
| `analysis` | doit | `POST /chapters/{id}/analyze`, `GET /chapters/{id}/mentions`, `GET /chapters/{id}/candidates`, `POST /candidates/{id}/confirm`, `POST /candidates/{id}/reject`, `POST /chapters/{id}/mentions/confirm-unambiguous` |

Erreurs : RFC 9457 (`application/problem+json`). Écritures idempotentes quand c'est utile (en-tête `Idempotency-Key` sur l'import).

---

## 6. Détection des personnages

1. **Extraction** : TXT et Markdown en direct ; découpage en blocs (paragraphes).
2. **Normalisation** : Unicode NFD, suppression des diacritiques, minuscules, apostrophes unifiées. On garde la table de correspondance vers les positions d'origine.
3. **Dictionnaire** : alias actifs du périmètre (série ou livre) chargés depuis `dictionary_entries`.
4. **Recherche** : automate Aho-Corasick sur tous les alias en une passe ; contrôle de frontière de mot.
5. **Résolution** :
   - alias porté par **un seul** personnage → candidat confiant (0,9 environ), confirmable en masse ;
   - alias partagé par plusieurs (« Alatir », « Nina », « Marcus ») → candidat **ambigu**, jamais attribué automatiquement ;
   - score de contexte : nom complet présent dans le même bloc ou les 3 blocs précédents, dernier nom complet cité, personnage de point de vue du chapitre, appartenance à un bungalow cité, personnage déjà confirmé plus haut. Si l'écart entre les deux meilleurs scores est insuffisant, le statut reste `A_REVOIR`.
6. **Suggestions** : les candidats sont stockés. Rien n'est une apparition tant que l'utilisateur n'a pas validé.
7. **Réancrage lors d'une nouvelle version** (devrait) : même empreinte de bloc = annotation reprise ; sinon recherche de `quote` + `prefix/suffix` dans le bloc proche ; échec → `A_REVOIR`.

Cas de test d'acceptation tirés du PDF : « Connor rejoignit Travis près du bungalow Hermès » (deux candidats non ambigus), « Alatir hocha la tête » (ambigu, deux options), « Edith » seul (un personnage), « Nina » seul (quatre options), « Christopher » (alias de Chris Rodriguez ET prénom de Christopher August : ambigu).

---

## 7. Sécurité

- **Mots de passe** : Argon2id (`Argon2PasswordEncoder` de Spring Security).
- **Jetons** : JWT signé RS256, durée 15 minutes + refresh. `catalog` publie la clé publique (JWKS) ; `characters` et `analysis` valident sans appeler `catalog`. Le jeton porte les espaces de travail et le rôle dans chacun.
- **Isolation** : `workspace_id` sur chaque table, filtre appliqué dans la couche d'accès aux données de chaque service (pas seulement dans les contrôleurs). Un accès hors espace renvoie `404`, sans révéler l'existence.
- **Rôles MVP** : propriétaire, auteur, lecteur. Vérification serveur à chaque opération.
- **Entrées** : validation Bean Validation, requêtes paramétrées uniquement, limite de taille d'import, assainissement du texte (pas de HTML stocké ; le front échappe tout).
- **Limitation des tentatives de connexion** : compteur par compte et IP, avec délai.
- **Secrets** : jamais dans le dépôt (CDC-03). Variables d'environnement lues depuis des Secrets Kubernetes, eux-mêmes chiffrés dans Git avec Sealed Secrets (à comparer à une alternative dans l'ADR). `gitleaks` en CI et en pre-commit.
- **Conteneurs** : image non root, système de fichiers en lecture seule, `securityContext` dans le chart, NetworkPolicy qui n'ouvre que Ingress → services et services → base/broker.
- **Journal d'audit** minimal (`audit_logs`) sur connexion, création/suppression d'entités, validation de mentions.

---

## 8. Arborescence du dépôt

Monorepo à la racine de `TP_Cloud/`. Le dossier `projet/` (prototype Go) reste en l'état comme référence jusqu'à ce que l'équipe décide de l'archiver.

```text
TP_Cloud/
├── app/
│   ├── README.md                  # cahier des charges LUM (existant)
│   └── implementation/README.md   # ce document
├── services/
│   ├── catalog/                   # Spring Boot, Maven, Flyway, Dockerfile
│   ├── characters/
│   └── analysis/
├── frontend/                      # React + TypeScript + Vite + Tailwind, Dockerfile nginx
├── contracts/
│   ├── events/*.schema.json       # contrats d'événements
│   └── openapi/                   # snapshots OpenAPI vérifiés en CI
├── deploy/
│   ├── helm/lum/                  # chart parapluie (sous-charts ou templates communs)
│   └── argocd/                    # Application(s) Argo CD (app-of-apps)
├── observability/                 # règles Prometheus, dashboards Grafana (JSON), alertes
├── loadtest/                      # scripts k6
├── infra/                         # Terraform (existant, étendu en §9.1)
├── .github/workflows/             # pipelines (à adapter à l'hébergeur Git retenu)
├── compose.yaml                   # dev local uniquement : postgres, rabbitmq, minio
└── docs/                          # ADR, C4, hébergement, coûts, PRA, runbook, journal IA
```

---

## 9. Plateforme

### 9.1 Terraform (CDC-05, CDC-06)

Le dossier `infra/` de la J1 (VM + load balancer + S3 + état distant) reste la base. On y ajoute, dans de nouveaux fichiers, sans casser l'état existant :

| Ressource | Rôle | Remarque |
| --- | --- | --- |
| Cluster MKS + pool de nœuds avec autoscaling | Héberge les services | Taille minimale/maximale à fixer avec le budget (§13) |
| Registry privé | Images des services | Utilisateur de pousse pour la CI, utilisateur de tirage pour le cluster |
| PostgreSQL managé | Trois schémas | Plan, sauvegardes et restauration à vérifier dans la doc OVHcloud |
| Buckets S3 | Manuscrits originaux, sauvegardes | Versioning, utilisateur limité à son bucket (comme à l'étape C6 bis) |
| Réseau privé existant | Rattacher MKS et la base | À valider (région, vRack) |

Les noms exacts des ressources du provider `ovh` (cluster Kubernetes, pool de nœuds, registry, base managée) sont à confirmer dans sa documentation avant d'écrire le code. Tout code généré passe `fmt`, `validate`, `tflint` et `checkov`/`trivy`, et se consigne dans `docs/journal-ia.md`.

Terraform installe aussi, **une seule fois**, Argo CD (provider Helm). Ensuite plus aucun `kubectl apply` manuel (CDC-09).

### 9.2 Images

Un `Dockerfile` multi-étapes par service (build Maven, exécution sur image JRE minimale, utilisateur non root). Les images sont taguées par SHA de commit. Aucun `latest`.

### 9.3 Helm (CDC-07, CDC-08)

Un chart parapluie `lum` avec un modèle commun de déploiement, instancié par service. Valeurs par défaut sûres :

- `resources.requests` et `resources.limits` renseignés pour chaque conteneur ;
- `livenessProbe` → `/actuator/health/liveness`, `readinessProbe` → `/actuator/health/readiness`, `startupProbe` pour la JVM ;
- `PodDisruptionBudget` et 2 réplicas pour `catalog` et `characters` ;
- `HorizontalPodAutoscaler` sur `analysis` (CPU ; en option, KEDA sur la profondeur de file RabbitMQ) ;
- `Ingress` avec TLS ;
- pas de broker dans le chart : l'adresse du broker managé arrive par variable d'environnement (en local, Compose ou kind).

### 9.4 GitOps (CDC-09)

Argo CD observe `deploy/`. La CI ne déploie pas : elle pousse l'image puis ouvre un commit qui change le tag dans `deploy/helm/lum/values-*.yaml`. Argo CD synchronise. Le journal des synchronisations et l'historique Git sont la preuve.

### 9.5 CI/CD (CDC-10)

| Étape | Outil proposé | Échec bloquant |
| --- | --- | --- |
| Build + tests unitaires + intégration | Maven + Testcontainers | oui |
| Couverture et qualité | JaCoCo, Checkstyle, SpotBugs (SonarQube/SonarCloud si le groupe le souhaite) | oui sur seuil |
| Secrets | gitleaks | oui |
| Dépendances | OWASP Dependency-Check ou Trivy fs | oui sur critique |
| Contrats | validation JSON Schema des événements, diff OpenAPI | oui |
| Image | Trivy image | oui sur critique |
| Publication | push vers le registry privé | |
| Déploiement | commit du tag, puis Argo CD | |
| E2E (après déploiement) | Playwright sur le parcours §2.1 | non bloquant au départ |

La plateforme CI dépend de l'hébergeur du dépôt Git (non précisé dans le dépôt actuel) : à fixer avant la J3.

### 9.6 Observabilité (CDC-11)

- Métriques : Micrometer → Prometheus (`kube-prometheus-stack`). Métriques métier : `lum_imports_total`, `lum_analysis_duration_seconds`, `lum_candidates_ambiguous_total`, `lum_outbox_pending`, profondeur de file RabbitMQ.
- Logs : JSON sur stdout avec `traceId` et `eventId`, collectés par Loki.
- Traces : `traceparent` propagé dans les en-têtes HTTP et AMQP (OpenTelemetry), pour suivre un import de bout en bout.
- Tableau de bord Grafana versionné dans `observability/dashboards/` : débit d'import, durée d'analyse, profondeur de file, erreurs, états des sondes, réplicas HPA.
- **Alerte** versionnée : « file `analysis` > 10 messages depuis plus de 2 minutes » (et en second : taux de 5xx > 5 %). Capture dans `docs/`.

### 9.7 Panne maîtrisée (CDC-12)

Scénario rejouable, à décrire dans `docs/runbook.md` :

| # | Panne injectée | Comportement attendu | Preuves |
| --- | --- | --- | --- |
| 1 | `analysis` arrêté (0 réplica) | L'import répond `202`, chapitre en `ANALYSE_EN_ATTENTE`, bandeau visible dans le lecteur ; l'alerte de file se déclenche ; au redémarrage la file se vide | logs, tableau de bord, alerte |
| 2 | RabbitMQ indisponible | L'import est enregistré, l'événement reste dans l'`outbox`, `lum_outbox_pending` monte ; republication automatique au retour | idem |
| 3 | `characters` indisponible | Circuit breaker ouvert, sélecteurs servis depuis le cache, infobulle en mode dégradé (« fiche indisponible ») ; lecture du texte intacte | logs Resilience4j |

L'équivalent du prototype « arrêter Analyse, importer un livre, observer la demande en attente » devient donc ce scénario. Commande type : `kubectl scale deploy lum-analysis --replicas=0` (une injection de panne, pas un déploiement).

---

## 10. Données de démonstration : l'importeur de Bingo Book (abandonné)

> **Abandonné le 10/12/2026** : plus de démo ni d'importeur. Toutes les données sont saisies à la main dans l'interface. Cette section est conservée pour mémoire.

Le PDF fournit des données fictives structurées de façon régulière. Un outil Java dédié (`tools/bingo-importer`) les convertit, ce qui sert à la fois de jeu de données et d'« assistant d'import » (CDC §24).

1. **Extraction** : Apache PDFBox. Le PDF contient du texte réel (pas de scan) ; pas d'OCR.
2. **Segmentation** : une fiche commence à une ligne seule suivie d'une ligne `Bungalow :`. Les titres de lettres (« A — Personnages ») et d'en-tête de tome sont ignorés.
3. **Rubriques** : `Bungalow`, `Parent divin` / `Parent divin proposé`, `Commandement`, `Rang`, `Arme`, `Spécialité`, `Pouvoirs spéciaux`, `Techniques secrètes`.
4. **Chaîne de rangs** : `Rang : B en 2004 → A en 2005 → S en 2006` → lignes de `character_rank_history`.
5. **Relevés** : une ligne par relevé. Motif de date `^(\d{4}) — (.+?)(?:, (\d+) ans)?\.`, statistiques `FOR (\d+) · VIT (\d+) · TEC (\d+) · POU (\d+) · END (\d+)`, puis `Rang`, `État`, `Rôle`. Les libellés (« Début d'été », « Après Manhattan ») deviennent des `narrative_dates` ordonnées par `ordinal`.
6. **Décès, défection, départ** : lignes sans statistiques (« Mort à Manhattan »…) → événement et statut narratif, pas un relevé.
7. **Statuts** : « proposé », « proposition narrative », « (fiction) », « à confirmer » → `PROVISOIRE`, `HYPOTHESE` ou `A_VERIFIER`.
8. **Aperçu avant insertion** : l'outil produit un rapport (fiches lues, relevés, valeurs > 100, anomalies de §1.4, lignes non reconnues). Rien n'est écrit sans validation. Les valeurs d'origine ne sont jamais modifiées.
9. **Isolation** : tout est inséré dans un espace de travail « Démo » marqué `is_demo`, séparé de tout projet réel.
10. **Textes de chapitres** : quelques chapitres courts à écrire pour la démo (3 ou 4 suffisent), contenant les cas du §6. À rédiger par l'équipe, pas générés depuis des textes protégés.

Remarque : les personnages sont fictifs et dérivés d'un univers existant. Gardez le dépôt privé et n'y mettez aucune donnée personnelle réelle.

---

## 11. Plan de réalisation

Les durées sont des estimations pour un groupe de 3 à 4 personnes (à ajuster). La colonne « Fait quand » dit ce qui doit exister pour passer à la suite.

### Étape 0 : cadrage (fin de J1 → début de J2)

- Fiche sujet à partir de §1 et §3 ; validation par l'enseignant, **dont la question du langage**.
- Créer le monorepo (§8), `.gitignore`, gitleaks en pre-commit.
- `compose.yaml` pour le dev (PostgreSQL, RabbitMQ, MinIO).

### Étape 1 : squelettes et contrats (J2)

| Tâche | Fait quand |
| --- | --- |
| 3 projets Spring Boot : actuator, logs JSON, OpenAPI, Flyway, Dockerfile | `docker compose up` démarre les trois, sondes vertes |
| Auth dans `catalog` (inscription, connexion, JWT, JWKS), filtre de workspace partagé (bibliothèque interne) | scénario 11 : un autre utilisateur reçoit 404 |
| Contrats d'événements (`contracts/events`) + outbox + consommateur idempotent | message produit puis traité, visible dans les logs |
| ADR 0001 (découpage), schéma C4 niveaux 1 et 2 | relus par un autre membre |
| Jalon CI minimal : build + tests | pipeline vert sur `main` |

### Étape 2 : cœur métier (J2 → J3)

| Tâche | Fait quand |
| --- | --- |
| `catalog` : univers → série → livre → partie → chapitre ; import TXT/Markdown ; versions ; blocs | scénarios 1 et 3 |
| `characters` : personnages uniques, alias, rattachement livres/séries | scénario 2 |
| `characters` : organisations, rangs, relevés, dates narratives, moyenne, valeurs > 100 | scénarios 7 et 8 |
| `characters` : `GET /characters/{id}/bingo-book?as_of=` avec les 14 rubriques | scénario 9 |
| `analysis` : normalisation, Aho-Corasick, ambiguïtés, candidats, confirmation | scénarios 4 et 5 |
| `tools/bingo-importer` + espace « Démo » | rapport d'aperçu propre, données chargées |
| Front : connexion, bibliothèque, fiche personnage, lecteur annoté avec infobulle, page Bingo Book | parcours §2.1 jouable en local |

### Étape 3 : déploiement (J3)

| Tâche | Fait quand |
| --- | --- |
| Terraform : MKS, registry, PostgreSQL managé, bucket | `terraform apply` depuis zéro ; état distant |
| Chart Helm `lum`, sondes, requests/limits, HPA, Ingress | `helm template` propre, `helm lint` vert |
| Argo CD installé par Terraform, application `lum` | un commit déploie, sans `kubectl apply` manuel |
| Pipeline complet (§9.5) | publication dans le registry puis commit du tag |
| ADR « managé ou auto-hébergé » ; PRA : objectifs et sauvegardes | relus |
| Test de charge k6 sur l'import et le Bingo Book | HPA observé |

### Étape 4 : exploitation (J4)

| Tâche | Fait quand |
| --- | --- |
| Prometheus, Grafana, Loki, dashboard + alerte versionnés | capture dans `docs/` |
| Les trois pannes de §9.7, rejouées par un autre membre | traces sauvegardées |
| PRA : sauvegarde, destruction, restauration, vérification (enregistrement créé avant la sauvegarde présent après) | tableau §5 du PRA rempli |
| Runbook, README racine, C4, coûts, journal IA | liens depuis le README |
| « Devrait » (relations, export Markdown, nouvelle version) | seulement si les « Doit » sont verts |
| Destruction finale et vérification | quatre listes vides (VM, volumes, LB, IP flottantes) + cluster supprimé |

### Règle de coupure

À la fin de la J3, si le parcours §2.1 ou le déploiement n'est pas vert, on **supprime des fonctionnalités**, on n'allonge pas le périmètre. Une démo fiable des « Doit » vaut mieux que dix pages à moitié branchées.

---

## 12. Tests

| Niveau | Outil | Couverture visée |
| --- | --- | --- |
| Unitaires | JUnit 5 | normalisation, scoring des ambiguïtés, moyenne (avec valeurs inconnues et > 100), âge, ordre des dates |
| Intégration | Testcontainers (PostgreSQL, RabbitMQ) | migrations Flyway, outbox, idempotence, événement bout en bout |
| API | Spring Boot Test / REST Assured | autorisations par rôle, isolation entre espaces (scénario 11), filtre `as_of` |
| Contrats | JSON Schema + diff OpenAPI | pas de changement cassant silencieux |
| E2E | Playwright | parcours §2.1 |
| Charge | k6 | import concurrent, lecture du Bingo Book |
| Sécurité | gitleaks, Trivy, tests d'accès | CI |

Tests de non-régression « Données » : l'importeur est testé sur 5 fiches du PDF (dont Edith Jackson et Connor Alatir) avec les valeurs attendues recopiées à la main.

---

## 13. Coûts et teardown (CDC-13)

Aucun prix n'est écrit ici : ils se relèvent dans le catalogue OVHcloud avec date et source (règle de `docs/couts.md`). À compléter après l'étape 3 à partir de `terraform state list`.

Lignes à prévoir dans `docs/couts.md` en plus de la J1 : nœuds du pool MKS (min et max de l'autoscaling), plan PostgreSQL managé, stockage de ses sauvegardes, registry, volumes persistants (RabbitMQ), load balancer créé par l'Ingress, IP flottante, buckets (objets et versions), trafic éventuel. Scénarios : détruit après usage, oublié un mois, autoscaling au plafond, « production » multi-zones.

Teardown : vider les buckets (versions comprises), `terraform destroy` de l'infra, puis des listes de contrôle OpenStack ; le bootstrap de l'état se détruit en dernier ou se garde, selon la consigne de l'énoncé J1. Le cluster et la base managée ne doivent pas rester allumés entre deux séances sans décision explicite.

---

## 14. Composant IA (facultatif)

Pas dans le MVP. S'il reste du temps en J4, une seule fonction : **résumé de chapitre suggéré** (statut `SUGGESTION_IA`, jamais confirmé automatiquement). Le CDC LUM interdit d'envoyer un manuscrit à un service externe sans consentement : prévoir un interrupteur par espace, désactivé par défaut. Pour le bonus du TP, il faut aussi : timeout, retry, repli (l'app fonctionne sans), limitation de débit, métriques de tokens/latence/coût, et un test de non-régression de prompt en CI. Ces contraintes coûtent plus de travail que la fonction elle-même : à n'engager qu'une fois le reste vert.

---

## 15. Risques et décisions à valider

| Risque | Impact | Parade |
| --- | --- | --- |
| Langage : Java imposé, prototype Go, CDC en Python | Réécriture, perte de temps | Confirmer **dès maintenant** avec l'enseignant ; ce plan suppose Java |
| MVP trop ambitieux | Déploiement non fini | Règle de coupure (§11) ; seuls les « Doit » comptent |
| Courbe MKS/Helm/Argo CD | Retard en J3 | Chart minimal d'abord (un service), puis dupliquer ; Compose en repli pour la démo locale |
| Coût du cluster oublié | Dépassement de budget | Alerte de consommation (3 € posée par l'enseignant), `terraform destroy` en fin de séance |
| Qualité de la détection sur noms partagés | Démo décevante | Cas du §6 testés dès l'étape 2 |
| Données du PDF incohérentes | Bruit dans la démo | Rapport d'anomalies (§1.4) : afficher l'incohérence est une fonctionnalité |
| Version des dépendances (Java, Spring Boot, chart tiers) | Surprises | Épingler toutes les versions le premier jour |

Questions à poser à l'enseignant (décisions du groupe déjà prises : pas de broker auto-hébergé, coûts minimaux, local d'abord) :

1. Java est-il obligatoire pour **tous** les services ? Le groupe pense que non, à confirmer.
2. Un repli « file dans PostgreSQL » est-il accepté pour CDC-02 si aucun broker managé n'est abordable ?
3. Quel hébergeur Git et quelle CI sont attendus ?
4. Un cluster MKS minimal et une base managée pendant J3-J4 rentrent-ils dans le budget ?

---

## 16. Documents à produire (liés au README racine)

| Document | Contenu | Quand |
| --- | --- | --- |
| `docs/fiche-sujet.md` | Fiche J1 à partir de ce plan | J1/J2 |
| `docs/adr/0001-decoupage.md` | Pourquoi 3 services, frontières, alternatives (monolithe modulaire) | J2 |
| `docs/adr/0002-broker.md` | broker managé vs repli file PostgreSQL (RabbitMQ en local seulement) | J2/J3 |
| `docs/adr/0003-managé-ou-auto-hébergé.md` | PostgreSQL, registry, S3, broker | J3 |
| `docs/adr/0004-gitops.md` | Argo CD, gestion des secrets | J3 |
| `docs/c4/` | Niveaux 1 et 2 | J2 |
| `docs/hebergement.md`, `docs/couts.md`, `docs/pra.md`, `docs/runbook.md` | Dossier d'hébergement | J1 à J4 |
| `docs/journal-ia.md` | Chaque usage de l'IA, corrections, validation | continu |
