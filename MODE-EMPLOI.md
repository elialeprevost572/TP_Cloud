# Mode d'emploi : utiliser LUM depuis zéro

LUM démarre **vide**. Aucune donnée d'exemple n'est chargée : tout ce que vous saisissez est conservé d'un lancement à l'autre, et vous pouvez compléter vos informations au fil du temps.

Toutes les commandes se lancent depuis la racine du dépôt (`TP_Cloud/`), dans un terminal.

## 1. Avant la première fois

Vérifier les outils (une seule fois) :

```sh
docker --version     # Docker Desktop doit être ouvert (baleine active)
java -version        # 21 ou plus
mvn -v               # 3.9 ou plus
node -v              # 20 ou plus
```

## 2. Premier lancement : créer le compte administrateur

```sh
scripts/dev.sh start
```

La toute première fois, la commande crée le fichier `.env` à partir de `.env.example`, puis **s'arrête volontairement** pour que vous le complétiez :

1. Ouvrir `.env`.
2. Choisir `LUM_ADMIN_EMAIL` et `LUM_ADMIN_PASSWORD` (8 caractères minimum). `LUM_ADMIN_NAME` est le nom affiché.
3. Relancer `scripts/dev.sh start`.

Le compte administrateur est créé au premier démarrage, avec un espace de travail vide. Ensuite, le mot de passe de `.env` n'est plus lu : le compte existant n'est jamais modifié (pour changer de mot de passe, il faudra une fonction de profil, pas prévue pour l'instant).

`.env` n'est jamais versionné (il est ignoré par Git). `LUM_ALLOW_REGISTRATION=false` supprime le bouton « Créer un compte » ; laissez `true` si vous voulez tester l'isolation entre deux comptes.

Le démarrage prend une vingtaine de secondes (plus la première fois : compilation et installation). Il se termine par :

```text
catalog     {"status":"UP",...}
characters  {"status":"UP",...}
analysis    {"status":"UP",...}
Interface : http://localhost:5173
```

Les trois lignes doivent afficher `UP`.

## 3. Se connecter

Ouvrir **http://localhost:5173** et se connecter avec l'adresse et le mot de passe de `.env`. Les sessions survivent à un redémarrage : la clé de signature est conservée dans `.keys/jwt-key.json` (fichier privé, hors Git).

## 4. Parcours de saisie, pas à pas

### A. La bibliothèque

1. **Bibliothèque**, en bas : formulaire **Créer**. Créer un **univers**, puis une **série** (choisir l'univers), puis des **tomes** (choisir la série et le numéro de tome). Un livre sans série apparaît sous **Livres indépendants**.
2. Chaque univers, série ou livre se corrige avec **Modifier** et se retire avec **Supprimer**. Un univers ou une série qui contient encore des éléments refuse la suppression et vous dit lesquels ; un livre non vide propose une suppression en cascade après confirmation.
3. Les suppressions sont logiques : les données restent en base, elles disparaissent seulement de l'interface.
4. Ouvrir un tome : **Modifier le livre** (titre, sous-titre, statut de rédaction, série, synopsis). Les nombres de parties, chapitres et mots sont calculés, vous ne les saisissez jamais.

### B. Parties et chapitres

1. Dans un tome, onglet **Parties et chapitres** : le champ « Parties du livre » en haut ajoute une partie. On peut aussi la créer **depuis le formulaire d'un chapitre**, avec **+ Nouvelle partie** à côté de la liste. Les flèches ↑ ↓ réordonnent ; **Modifier** renomme ; **Supprimer** retire la partie mais garde ses chapitres (ils passent « sans partie »).
2. Onglet **Écrire ou importer un chapitre** : choisir la partie, le numéro, le titre, l'année narrative et le moment, puis **écrire le texte directement** (paragraphes séparés par une ligne vide) ou choisir un fichier `.txt` / `.md`. **Créer le chapitre**.
3. Dans la liste d'un tome, chaque chapitre propose : ↑ ↓, **Modifier le texte** (charge le texte actuel et enregistre une **nouvelle version**, l'ancienne reste disponible), **Informations** (titre, numéro, partie, statut, date narrative) et **Supprimer**. Un chapitre garde le même identifiant quand on le renomme, le renumérote ou le déplace.

### C. Les personnages

1. Menu **Personnages** → **Nouveau personnage**.
2. **Noms** : plusieurs prénoms et plusieurs noms sont possibles (boutons « + Prénom », « + Deuxième prénom », « + Nom »). Le nom affiché est calculé et prévisualisé. Chaque nom devient un alias utilisé par la recherche et par la détection dans les chapitres.
3. **Surnoms, noms de code, titres**, puis l'**identité** (genre, espèce, origine, naissance, importance de 0 à 5, description, famille) et les **livres** où le personnage apparaît. Un personnage rattaché à cinq tomes reste une seule fiche.
4. Sur la fiche, onglet **Identité** : tout se corrige (noms, informations), et on y saisit :
   - le **statut narratif daté** : décès, mort présumée, disparition, résurrection, retour, défection, départ, retrait. Le statut affiché se déduit de cet historique ; sans événement, le personnage est vivant ;
   - le **parent divin**, avec son statut de validation (confirmé, provisoire, hypothèse…) ;
   - les **rattachements aux livres** (personnage du livre, ou simplement mentionné) ;
   - les **alias**, et la **suppression** du personnage (logique).
5. Le menu **Personnages** est l'abécédaire : barre de lettres, tri par prénom ou par nom, affichage liste, tableau ou fiches, recherche sans accents ni majuscules (y compris dans les alias).

### D. Voir les personnages dans un chapitre

1. Ouvrir un chapitre : les noms connus sont repérés (soulignés en pointillés). Un nom porté par plusieurs personnages (« Alatir » pour Connor et Travis) est surligné en orange et n'est attribué que sur votre choix.
2. **Confirmer les occurrences non ambiguës**, ou cliquer un nom pour choisir le personnage. Sélectionner un mot du texte permet de l'annoter (surnom, périphrase).
3. Survoler un nom confirmé donne l'état du personnage **à la date du chapitre** ; cliquer ouvre une fiche rapide sans perdre la position de lecture.
4. Après avoir ajouté un alias à un personnage, **Réanalyser le chapitre** pour le détecter.

### E. Le Bingo Book d'un personnage (onglets de la fiche)

Chaque fait est daté : une **année** et, au choix, un **moment** de l'année (début d'été, Manhattan…) ou un moment de votre choix (« Autre moment… » avec sa place dans l'année). Aucun jour n'est jamais inventé.

- **Rangs** : l'historique des rangs (C en 2004, B en 2005…). Le rang courant s'affiche dans l'en-tête. Le rang ne se calcule jamais à partir des statistiques. L'échelle (D- à X par défaut) se modifie dans le menu **Rangs et statistiques**, qui règle aussi le plafond éventuel des statistiques (aucun par défaut, une valeur peut dépasser 100).
- **Statistiques** : **Ajouter un relevé** (FOR, VIT, TEC, POU, END, âge déclaré, rang noté, état physique, événement). Plusieurs relevés par année sont possibles. **Une case vide est une valeur inconnue, jamais 0** ; la moyenne n'apparaît que si les cinq valeurs sont connues. Chaque relevé se corrige ou se supprime.
- **Organisations** : l'appartenance à un bungalow, une faction, une armée… (successives ou simultanées) et les fonctions de **commandement** (plusieurs chefs simultanés possibles). Les organisations elles-mêmes se créent dans le menu **Organisations** (type, symbole, parente, dates de création et de dissolution) ; leur page liste leurs membres et leurs chefs.
- **Équipement et pouvoirs** : armes (propriétaires successifs, mode d'acquisition, niveau de maîtrise), pouvoirs (acquisition, éveil, perte, restrictions), techniques (première maîtrise et première utilisation), spécialités. Les éléments viennent du menu **Armes, pouvoirs, techniques** : un élément existe une fois et se rattache à plusieurs personnages. Une technique peut exiger des armes et des pouvoirs. Acquérir une arme ne modifie jamais les statistiques.
- **Blessures et sauvetages** : une blessure (type, localisation, gravité, soigneur, guérison, séquelles) et un sauvetage (sauveteur, sauvé, autres participants, danger, conséquences). Un sauvetage se saisit une fois et apparaît dans les deux fiches.
- **Bingo Book** : la fiche assemble tout cela en 14 rubriques. **Consulter à la date** (année + moment) masque ce qui n'est pas encore arrivé ; la saisie est désactivée dans ce mode.

## 5. Ce qui n'est pas encore saisissable dans l'interface

Ces éléments sont prévus dans les étapes suivantes du plan :

- biographie et psychologie, relations entre personnages et graphe ;
- événements, frise chronologique et lieux, mode lecteur ;
- secrets, intrigues, alertes de continuité, personnages inconnus détectés dans un chapitre ;
- recherche globale, tableaux de bord, exports PDF, import DOCX ;
- image de profil d'un personnage et liens familiaux structurés (la famille se saisit en texte libre) ;
- rôles propres à un tome ou une série (remarque notée, à concevoir).

## 6. Vos données : conservation, sauvegarde, remise à zéro

Les données vivent dans la base PostgreSQL du volume Docker `pgdata` : elles survivent à `stop`, à `start` et au redémarrage de l'ordinateur.

| Je veux… | Commande |
| --- | --- |
| Voir si tout tourne | `scripts/dev.sh status` |
| Arrêter (les données sont conservées) | `scripts/dev.sh stop` |
| Faire une **sauvegarde** | `scripts/dev.sh backup` → `backups/<date-heure>/lum.dump` |
| **Restaurer** la dernière sauvegarde (ou une précise) | `scripts/dev.sh restore` ou `scripts/dev.sh restore backups/<dossier>` : demande de taper `RESTAURER`, et sauvegarde d'abord l'état actuel |
| Repartir d'une base **vide** | `scripts/dev.sh wipe` : sauvegarde automatique, puis demande de taper `EFFACER` |
| Relancer après une modification du code Java | `scripts/dev.sh stop && REBUILD=1 scripts/dev.sh start` |

Le dossier `backups/` est ignoré par Git. Pensez à le copier ailleurs de temps en temps : si le volume Docker disparaît, vos sauvegardes sont votre seule copie. Après un `wipe`, le compte administrateur de `.env` est recréé au prochain démarrage.

Le front se recharge tout seul quand on modifie `frontend/src`.

## 7. Tests automatiques

```sh
(cd services && mvn test)        # unitaires + tests d'API (vrai PostgreSQL via Docker : Docker doit tourner, sinon ces tests sont ignorés)
(cd frontend && npm run build)   # typage et build
```

## 8. En cas de problème

| Symptôme | Cause probable | Que faire |
| --- | --- | --- |
| `.env créé… relancez` | Premier lancement | Compléter `.env` (voir §2), puis relancer |
| `Cannot connect to the Docker daemon` | Docker Desktop fermé | L'ouvrir, attendre que la baleine soit stable, relancer `scripts/dev.sh start` |
| `LUM_ADMIN_PASSWORD est vide / trop court` au démarrage de `catalog` | `.env` incomplet | Corriger `.env`, relancer. Lire `.run/catalog.log` |
| Un service n'est pas `UP` | Port pris, base absente | Lire `.run/catalog.log` (ou `characters`, `analysis`) |
| `Port 5173 is in use` ou port 808x occupé | Une ancienne instance tourne encore | `lsof -nP -iTCP:5173 -sTCP:LISTEN` pour trouver le processus, puis l'arrêter |
| Je ne peux plus me connecter | Mot de passe de `.env` modifié après la création du compte | Le compte existant garde son ancien mot de passe. Pour repartir de zéro : `scripts/dev.sh wipe` |
| Renvoyé vers la page de connexion | Session expirée (7 jours), fichier `.keys/jwt-key.json` supprimé, ou compte supprimé par un `wipe` | Se reconnecter. Une coupure passagère (veille de l'ordinateur, service qui redémarre) ne déconnecte plus : un message « Le serveur ne répond pas pour le moment » s'affiche et la session est conservée |
| Un chapitre reste « Analyse en attente » | `analysis` arrêté | `scripts/dev.sh status`, puis `scripts/dev.sh start` |
| Un nom attendu n'est pas détecté | L'alias n'existe pas | Fiche du personnage → Identité → Alias, puis **Réanalyser le chapitre** |
| Un écran affiche une erreur après une mise à jour du code | Les services tournent avec d'anciens fichiers | `scripts/dev.sh stop` puis `scripts/dev.sh start` (les mises à jour de la base s'appliquent toutes seules, sans perte) |
| Lien « ouvrir » d'une apparition qui mène à une erreur | Le chapitre a été supprimé | Limite connue : les apparitions d'un chapitre supprimé ne sont pas encore nettoyées |
| Page blanche ou bouton sans effet | Erreur dans le navigateur | Ouvrir la console du navigateur (Cmd+Option+J dans Chrome) et noter le message |

En cas d'anomalie visuelle, une capture d'écran avec l'adresse de la page et le message éventuel suffit pour la corriger.
