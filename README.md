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

Docker, Java 21 ou plus récent, Maven 3.9 ou plus récent, Node 20 ou plus récent.

### Démarrer

Pas à pas, de la création du compte à la saisie des données : [`MODE-EMPLOI.md`](MODE-EMPLOI.md).

```sh
scripts/dev.sh start        # PostgreSQL + RabbitMQ, compile si besoin, lance les 3 services et le front
```

Au tout premier lancement, `scripts/dev.sh start` crée `.env` depuis `.env.example` puis s'arrête : ouvrez `.env`, choisissez `LUM_ADMIN_EMAIL` et `LUM_ADMIN_PASSWORD` (8 caractères minimum), puis relancez la commande. Le compte administrateur est créé au premier démarrage de `catalog` avec un espace de travail vide ; ensuite, le mot de passe de `.env` n'est plus lu (le compte existant n'est jamais modifié). `LUM_ALLOW_REGISTRATION=false` ferme le bouton « Créer un compte ».

Ouvrir http://localhost:5173 et se connecter. L'application démarre vide : aucune donnée d'exemple n'est chargée.

- `scripts/dev.sh status` : état des sondes de santé.
- `scripts/dev.sh stop` : arrête tout ; les données restent dans le volume Docker `pgdata`.
- `REBUILD=1 scripts/dev.sh start` : recompile les services. **Arrêtez-les d'abord** : recompiler un jar en cours d'exécution le casse.
- Journaux : `.run/<service>.log`.
- `scripts/dev.sh backup` : sauvegarde complète de la base dans `backups/<horodatage>/lum.dump` (dossier ignoré par Git).
- `scripts/dev.sh restore [dossier]` : remplace les données actuelles par une sauvegarde (la dernière par défaut) ; demande de taper `RESTAURER` et sauvegarde d'abord l'état actuel.
- `scripts/dev.sh wipe` : efface toutes les données locales ; sauvegarde automatique, puis demande de taper `EFFACER`.
- Les sessions survivent aux redémarrages : la clé de signature est conservée dans `.keys/jwt-key.json` (hors dépôt, lisible par vous seul). La supprimer déconnecte tout le monde.

Les identifiants de développement (`lum` / `lum`) sont des valeurs jetables. La configuration passe entièrement par des variables d'environnement, avec des valeurs par défaut pour le local : `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `JWKS_URI`, `CHARACTERS_URL`, `PORT`, `JWT_ACCESS_MINUTES`, `LUM_ADMIN_EMAIL`, `LUM_ADMIN_PASSWORD`, `LUM_ADMIN_NAME`, `LUM_ALLOW_REGISTRATION`, `LUM_JWT_KEY_FILE`.

### Données

Toutes les données sont saisies à la main dans l'interface. Elles sont conservées dans le volume Docker `pgdata` d'un lancement à l'autre.

### Parcours principal

1. **Bibliothèque** : créer un univers, une série et ses tomes ; chaque tome affiche ses parties, ses chapitres et son nombre de mots, tous calculés.
2. **Chapitre** : importer ou saisir un texte. Les noms des personnages connus sont soulignés. Un nom partagé par plusieurs personnages est surligné en orange et n'est attribué que sur votre choix.
3. **Personnages** : fiche, Bingo Book en 14 rubriques dans l'ordre normalisé, « Consulter à la date ».
4. **Statistiques** : évolution des relevés (valeurs au-delà de 100 acceptées), moyennes annuelles, meilleur relevé de chaque année, maximums par caractéristique.
5. **Rangs et statistiques** : l'échelle par défaut va de D- à X. On peut ajouter un rang entre deux autres, renommer ou supprimer un rang, et fixer ou retirer un plafond de statistiques.
6. **Bibliothèque → « Exporter le Bingo Book »** : fichier Markdown trié par prénom.

### Tests

```sh
(cd services && mvn test)                                  # unitaires + tests d'API du catalog sur un vrai PostgreSQL (Testcontainers : Docker doit tourner, sinon ces tests sont ignorés)
(cd frontend && npm run build)                             # typage + build
```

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

- La détection cherche chaque alias normalisé dans le texte, sans automate Aho-Corasick. C'est suffisant pour quelques centaines d'alias par chapitre.
- Fait (au 11/12/2026) :
  - [x] authentification, rôles (propriétaire, administrateur, auteur, éditeur, lecteur), membres, profil, changement de mot de passe, espaces de travail multiples ;
  - [x] hiérarchie univers → chapitre, import TXT/Markdown/HTML/DOCX, import de plusieurs fichiers, d'une archive ZIP ou d'un livre complet (découpé aux titres « Chapitre N », avec aperçu), versions, export Markdown du livre ;
  - [x] détection des personnages, ambiguïtés, validation, personnages inconnus (créer la fiche, alias, ignorer) ;
  - [x] personnages, alias, organisations, commandement, rangs, relevés, Bingo Book en 14 rubriques, armes, pouvoirs, techniques, blessures, sauvetages ;
  - [x] abécédaire biographique en 20 rubriques (traits, apparence, évolution, citations, secrets, lieux, intrigues) ;
  - [x] relations dirigées avec relevés ATT/CON/RES/LOY/TEN/AMO/DEP/COM, événements relationnels, graphe relationnel filtrable ;
  - [x] indicateurs psychologiques configurables (MAT, STA, LEA, INS, CFS, TRA) ;
  - [x] lieux hiérarchiques, intrigues, secrets révélés à une date ;
  - [x] consultation à une date (mode chronologique) et mode lecteur sans révélations (faits confirmés seulement, relations secrètes et secrets non révélés masqués) ;
  - [x] progression de lecture, tableau de bord, recherche globale ;
  - [x] export Markdown du Bingo Book ;
  - [x] échelle de rangs, statistiques militaires et moments de l'année propres à chaque série ou tome (héritage : tome → série → global ; un nouveau tome prend l'échelle globale, ses moments partent vides) ; chaque date porte son tome, donc « 2007 — Bataille de Manhattan » du tome 1 et du tome 2 sont distinctes ;
  - [x] relations : création depuis la fiche, consultation et édition dans le graphe filtrable ;
  - [x] formulaires personnalisables par tout / univers / série / tome (le plus précis l'emporte) : champs par défaut masqués, renommés ou dotés d'une liste de propositions fixes, champs supplémentaires saisissables dans les formulaires. Branchés pour armes, pouvoirs, techniques, spécialités, organisations et informations du personnage (dont le parent divin). Écran : « Champs personnalisés » et onglet « Formulaires » d'un tome ;
  - [x] étude par tome : filtres organisation, année et événement ; rang au début (dernier rang antérieur, à défaut premier de la période).
- Abandonné : l'importeur de Bingo Book (PDF). Les données sont saisies à la main.
- Pas encore faits :
  - [ ] import PDF et EPUB (les fichiers sont refusés avec un message clair) ;
  - [ ] vérification d'e-mail et réinitialisation par e-mail (il n'y a pas de service de messagerie : un propriétaire ou administrateur génère un mot de passe provisoire, et une « invitation » ajoute un compte existant par son e-mail) ;
  - [ ] stockage des fichiers originaux dans S3 (les textes sont en base) ;
  - [ ] règles de continuité et notifications d'incohérences narratives ;
  - [ ] comparaison entre versions d'un chapitre, annotations réancrées entre versions ;
  - [ ] export PDF ;
  - [ ] la détection des personnages se fait par règles ; aucune analyse par IA.
- Un changement de rôle ne s'applique qu'au prochain renouvellement du jeton de la personne concernée (au plus une heure, ou à sa reconnexion).
- La clé de signature JWT est conservée dans `.keys/jwt-key.json` (hors Git) : redémarrer `catalog` ne déconnecte pas les utilisateurs. En hébergement, elle viendra d'un secret monté à cet emplacement (`LUM_JWT_KEY_FILE`).
- Pas encore de Dockerfiles, de chart Helm ni de pipeline : ces éléments arriveront avec l'hébergement.
