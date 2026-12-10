# CAHIER DES CHARGES — LITERARY UNIVERSE MANAGER

**Nom provisoire du projet :** Literary Universe Manager (LUM)  
**Type :** application web de gestion, de documentation et de consultation d'univers littéraires.  
**Architecture :** application full-stack avec authentification, API et base de données relationnelle.  
**Langue initiale de l'interface :** français.  
**Évolutivité :** prise en charge de plusieurs utilisateurs, univers, séries, livres et systèmes de classification.

# 1. Présentation générale du projet

## 1.1. Objectif

Développer une application web permettant à un auteur de centraliser, organiser, modifier et consulter l'intégralité des informations relatives à ses œuvres littéraires et à leurs univers.

La plateforme doit permettre de gérer :

- Des univers littéraires.
- Des séries de livres.
- Des livres indépendants.
- Des tomes appartenant à des séries.
- Des parties et sous-parties.
- Des chapitres et leurs contenus.
- Des personnages.
- Des abécédaires biographiques.
- Des abécédaires militaires de type Bingo Book.
- Des registres relationnels.
- Des registres chronologiques.
- Des événements.
- Des organisations et factions.
- Des lieux.
- Des armes, équipements et objets.
- Des pouvoirs et techniques.
- Des statistiques évolutives.
- Des intrigues principales et secondaires.
- Des secrets et informations narratives.

Toutes ces données doivent être interconnectées et consultables depuis une interface unique.

## 1.2. Principes fondamentaux

L'application doit respecter les principes suivants :

- Normalisation stricte de la base de données.
- Centralisation des informations.
- Absence de duplication inutile.
- Conservation de l'historique des modifications.
- Gestion de la temporalité narrative.
- Navigation bidirectionnelle entre les entités.
- Recherche globale et contextuelle.
- Génération automatique des abécédaires et registres.
- Distinction entre les informations confirmées, provisoires et hypothétiques.
- Respect de la confidentialité des œuvres.
- Possibilité d'adapter le système à différents univers littéraires.

Un abécédaire ne doit pas constituer une copie indépendante des données. Il doit être une représentation dynamique des informations enregistrées dans la base de données.

# 2. Architecture technique recommandée

## 2.1. Frontend

Utiliser :

- React.
- TypeScript.
- Next.js.
- Tailwind CSS.
- shadcn/ui pour les composants d'interface.
- TanStack Query pour les appels API et la gestion du cache.
- React Hook Form et Zod pour les formulaires.
- TipTap ou un éditeur équivalent pour l'édition et l'annotation des chapitres.
- Recharts pour les graphiques statistiques.
- Cytoscape.js ou React Flow pour les graphes relationnels.

L'interface doit être responsive et adaptée principalement à une utilisation sur ordinateur, tout en restant consultable sur tablette et mobile.

## 2.2. Backend

Utiliser :

- Python.
- FastAPI.
- SQLAlchemy.
- Alembic pour les migrations.
- Pydantic pour la validation des données.
- Une API REST documentée avec OpenAPI.

Le backend doit gérer l'ensemble de la logique métier, les autorisations, les imports, les exports, les recherches et les traitements textuels.

## 2.3. Base de données

Utiliser PostgreSQL.

La base de données doit respecter au minimum la troisième forme normale (3NF).

Les relations entre entités doivent être matérialisées par des clés étrangères et des tables d'association.

Les champs JSONB ne doivent pas être utilisés pour remplacer des relations structurées, notamment pour les personnages, statistiques, relations, apparitions et événements.

## 2.4. Stockage des fichiers

Utiliser un système de stockage compatible S3, par exemple MinIO en environnement local.

Les fichiers originaux uploadés doivent être conservés séparément de leur contenu textuel extrait.

La base de données doit contenir les métadonnées des fichiers, leurs références de stockage, leur propriétaire et leurs versions.

## 2.5. Déploiement

Prévoir une architecture conteneurisée avec Docker et Docker Compose.

Services principaux :

- Frontend.
- Backend.
- PostgreSQL.
- Stockage de fichiers.
- Worker de traitement asynchrone.
- Redis si nécessaire pour la file de tâches.

Le projet doit pouvoir être exécuté localement sur macOS, Windows et Linux, puis déployé sur un serveur distant.

# 3. Authentification et gestion des utilisateurs

## 3.1. Authentification

La plateforme doit proposer :

- Création de compte.
- Connexion par adresse électronique et mot de passe.
- Déconnexion.
- Réinitialisation du mot de passe.
- Modification du profil.
- Gestion sécurisée des sessions.
- Vérification de l'adresse électronique.

Les mots de passe doivent être hachés avec Argon2id ou un mécanisme équivalent.

Aucun mot de passe ne doit être stocké en clair.

## 3.2. Espaces de travail

Chaque utilisateur dispose d'un espace de travail privé contenant ses projets littéraires.

Un utilisateur peut posséder plusieurs espaces de travail.

Prévoir la possibilité d'inviter d'autres utilisateurs à collaborer sur un projet.

## 3.3. Rôles et permissions

| Rôle | Permissions |
|---|---|
| Propriétaire | Accès complet, gestion des membres et suppression |
| Administrateur | Gestion du contenu et des paramètres |
| Auteur | Création et modification des données narratives |
| Éditeur | Correction et modification des contenus autorisés |
| Lecteur | Consultation uniquement |

Les autorisations doivent être vérifiées côté serveur pour chaque opération.

Un utilisateur ne doit jamais pouvoir accéder aux données d'un espace auquel il n'appartient pas.

# 4. Hiérarchie des œuvres littéraires

## 4.1. Structure générale

La plateforme doit prendre en charge la hiérarchie suivante :

```text
Utilisateur
└── Espace de travail
    └── Univers littéraire
        ├── Série A
        │   ├── Tome 1
        │   │   ├── Partie 1
        │   │   │   ├── Chapitre 1
        │   │   │   ├── Chapitre 2
        │   │   │   └── Chapitre 3
        │   │   └── Partie 2
        │   ├── Tome 2
        │   └── Tome 3
        ├── Série B
        └── Livre indépendant
```

Les univers et séries doivent être facultatifs dans le parcours de création d'un livre indépendant. Une structure interne doit néanmoins garantir son rattachement à un espace de travail.

## 4.2. Univers littéraire

Informations à enregistrer :

- Identifiant unique.
- Nom.
- Description.
- Image de couverture.
- Genre.
- Règles générales de l'univers.
- Système chronologique.
- Système de classification des personnages.
- Système de pouvoirs.
- Statut.
- Date de création.
- Date de dernière modification.

Un univers peut contenir plusieurs séries et plusieurs livres indépendants.

## 4.3. Série

Informations à enregistrer :

- Identifiant unique.
- Univers de rattachement.
- Titre.
- Description.
- Couverture.
- Genre.
- Synopsis général.
- Statut de rédaction.
- Ordre des livres.
- Chronologie générale.

## 4.4. Livre ou tome

Informations à enregistrer :

- Identifiant unique.
- Série de rattachement, facultative.
- Univers de rattachement.
- Titre.
- Sous-titre.
- Numéro de tome.
- Synopsis.
- Couverture.
- Date ou période narrative.
- Statut de rédaction.
- Ordre de lecture.
- Nombre de parties.
- Nombre de chapitres.
- Nombre de mots.

Les nombres de parties, chapitres et mots doivent être calculés automatiquement.

## 4.5. Partie

Un livre peut contenir plusieurs parties.

Une partie peut éventuellement contenir des sous-parties.

Informations :

- Identifiant.
- Livre de rattachement.
- Partie parente éventuelle.
- Numéro.
- Titre.
- Description.
- Position dans le livre.

Les parties doivent pouvoir être réorganisées sans modifier leurs identifiants.

## 4.6. Chapitre

Informations :

- Identifiant unique et permanent.
- Livre de rattachement.
- Partie de rattachement, facultative.
- Numéro affiché.
- Titre.
- Position dans le livre.
- Date narrative de début.
- Date narrative de fin.
- Lieu principal.
- Personnage de point de vue.
- Résumé.
- Contenu.
- Statut de rédaction.
- Nombre de mots.
- Version actuelle.
- Date de création.
- Date de modification.

Un chapitre doit conserver son identifiant même s'il est déplacé, renommé ou renuméroté.

# 5. Tableau de bord et navigation

## 5.1. Page d'accueil après connexion

Afficher :

- Les univers de l'utilisateur.
- Ses séries.
- Ses livres indépendants.
- Les projets récemment consultés.
- Les chapitres récemment modifiés.
- Les personnages récemment consultés.
- Les statistiques générales.
- Les notifications d'incohérences narratives.
- Un bouton de création de projet.

## 5.2. Page d'une série

Afficher les tomes sous forme de bibliothèque.

Chaque série doit proposer les onglets suivants :

- Vue d'ensemble.
- Livres.
- Personnages.
- Abécédaire biographique.
- Bingo Book.
- Relations.
- Chronologie.
- Chapitres.
- Organisations.
- Lieux.
- Armes et objets.
- Pouvoirs et techniques.
- Intrigues.
- Statistiques.
- Paramètres.

Les informations affichées doivent être filtrées sur la série sélectionnée.

## 5.3. Page d'un livre

Chaque livre doit proposer les onglets suivants :

- Vue d'ensemble.
- Manuscrit.
- Parties et chapitres.
- Personnages.
- Abécédaire biographique.
- Bingo Book.
- Relations.
- Chronologie.
- Registre des apparitions.
- Événements.
- Intrigues.
- Statistiques.
- Export.

L'utilisateur doit pouvoir basculer entre une vue limitée au livre et une vue étendue à la série.

# 6. Gestion des personnages

## 6.1. Principe de rattachement

Un personnage doit posséder une identité unique.

Il peut être associé :

- À un livre indépendant.
- À une série.
- À un ou plusieurs livres d'une série.
- À plusieurs séries d'un même univers.
- À plusieurs chapitres.
- À plusieurs organisations au cours du temps.

Un personnage associé à plusieurs livres ne doit jamais être dupliqué.

Par exemple, Connor Alatir doit conserver le même identifiant dans les tomes 1 à 5. Ses informations, ses statistiques, ses relations et ses apparitions évoluent au cours du récit, mais son identité reste unique.

Prévoir une table d'association entre personnages et livres.

Le rattachement à une série doit être explicite ou déductible de ses rattachements aux livres de cette série.

La simple mention d'un personnage dans un chapitre ne doit pas nécessairement signifier qu'il participe activement à l'intrigue du livre.

## 6.2. Identité générale

Informations à enregistrer :

- Identifiant unique.
- Prénom.
- Nom.
- Deuxième prénom.
- Nom complet affiché.
- Surnoms.
- Pseudonymes.
- Alias.
- Date de naissance.
- Date de décès éventuelle.
- Genre.
- Espèce ou nature.
- Nationalité ou origine.
- Parent divin, si applicable.
- Famille mortelle.
- Fratrie.
- Image de profil.
- Description générale.
- Statut narratif.
- Niveau d'importance.

L'âge doit être calculé automatiquement lorsque la date de naissance et la date narrative sont suffisamment précises.

Il doit rester possible de renseigner un âge approximatif ou explicitement indiqué dans le récit.

## 6.3. Statut narratif

Prévoir notamment :

- Vivant.
- Décédé.
- Disparu.
- Présumé mort.
- Ressuscité.
- Immortel.
- Inconnu.
- Retiré.
- Déserteur.

Les statuts doivent pouvoir évoluer dans le temps.

Un personnage décédé en 2007 doit apparaître vivant lorsque l'utilisateur consulte sa fiche dans le contexte d'un chapitre de 2006.

## 6.4. Alias et noms alternatifs

Créer une table spécifique pour les alias.

Exemples :

- Connor Alatir.
- Connor.
- Alatir.
- Surnom personnel.
- Nom de code.
- Ancien nom.
- Titre honorifique.

Chaque alias doit pouvoir être associé à :

- Une période de validité.
- Une langue.
- Un niveau d'ambiguïté.
- Une catégorie.
- Un statut actif ou inactif.

Ces alias seront utilisés par le moteur de recherche et le système de détection des personnages dans les chapitres.

# 7. Abécédaire militaire — Bingo Book

## 7.1. Principe

Le Bingo Book doit conserver la structure normalisée déjà établie.

Chaque personnage doit disposer d'un dossier militaire généré à partir de ses données structurées.

L'ordre d'affichage doit être strictement identique pour tous les personnages.

Structure obligatoire :

1. Nom du personnage.
2. Bungalow ou organisation.
3. Parent divin.
4. Commandement et responsabilités.
5. Évolution des rangs.
6. Armes et équipements.
7. Spécialités.
8. Pouvoirs spéciaux.
9. Techniques secrètes.
10. Évolution chronologique et statistiques.
11. Blessures et états physiques.
12. Participation aux événements militaires.
13. Sauvetages.
14. Défection, départ ou décès éventuel.

Les rubriques non applicables peuvent être masquées à l'affichage, mais leur structure doit rester disponible.

## 7.2. Bungalows et organisations

Les bungalows ne doivent pas être de simples chaînes de caractères.

Créer une entité Organization pouvant représenter :

- Un bungalow.
- Une faction.
- Une armée.
- Une équipe.
- Une alliance.
- Une famille.
- Une institution.
- Une unité militaire.

Chaque organisation possède :

- Un nom.
- Un type.
- Une description.
- Un symbole.
- Une organisation parente éventuelle.
- Une date de création.
- Une date de dissolution.

Créer une table d'appartenance temporelle.

Un personnage peut appartenir à plusieurs organisations à différentes périodes, voire simultanément.

Exemple :

```text
Connor Alatir
Organisation : Bungalow Hermès
Début : avant 2004
Fin : non renseignée
Fonction : membre
```

## 7.3. Commandement

Créer une entité distincte pour les fonctions de commandement.

Informations :

- Personnage.
- Organisation.
- Fonction.
- Date de début.
- Date de fin.
- Événement de nomination.
- Événement de fin de fonction.
- Motif de fin.
- Niveau de responsabilité.

Le système doit autoriser plusieurs chefs simultanés.

Exemple :

Connor Alatir et Travis Alatir peuvent être co-chefs du bungalow Hermès à partir de 2005.

## 7.4. Rangs militaires

Le système de rang initial est :

| Rang | Ordre |
|---|---:|
| D | 1 |
| C | 2 |
| B | 3 |
| A | 4 |
| S | 5 |
| S+ | 6 |
| X | 7 |

Le système doit également permettre :

- La création de rangs personnalisés.
- L'ajout de rangs intermédiaires.
- La définition d'un ordre hiérarchique.
- La définition d'une description.
- L'utilisation de systèmes différents selon les univers.

Le rang ne doit pas être calculé automatiquement à partir de la moyenne des statistiques.

Il s'agit d'une classification indépendante pouvant tenir compte de la polyvalence, de l'expérience, de la maîtrise technique et de la dangerosité.

Chaque changement de rang doit être historisé.

Exemple :

```text
Connor Alatir
2004 : C
2005 : B
2006 : A
2007 — Début d'été : S
2007 — Manhattan : S+
```

La chaîne d'évolution des rangs doit être générée automatiquement.

## 7.5. Statistiques militaires

Les cinq caractéristiques normalisées sont obligatoires pour le système Bingo Book initial.

| Code | Caractéristique |
|---|---|
| FOR | Force |
| VIT | Vitesse |
| TEC | Technique |
| POU | Pouvoir |
| END | Endurance |

Chaque relevé statistique doit contenir :

- Identifiant du personnage.
- Date narrative.
- Période narrative.
- Âge éventuel.
- Événement associé.
- FOR.
- VIT.
- TEC.
- POU.
- END.
- Rang applicable.
- État physique.
- État psychologique éventuel.
- Rôle dans l'événement.
- Commentaire.
- Source narrative.
- Statut de validation.

Les valeurs sont normalement comprises entre 0 et 100.

Toutefois, le système doit autoriser le dépassement de 100 lorsque le système de classification de l'univers le permet.

Exemple : Edith Jackson après son bain dans le Styx.

Ne pas limiter les valeurs à 100 au niveau global de la base de données.

Les limites doivent être configurables.

La moyenne doit être calculée automatiquement :

```text
Moyenne = (FOR + VIT + TEC + POU + END) / 5
```

Une donnée inconnue ne doit jamais être remplacée automatiquement par zéro.

## 7.6. Temporalité des statistiques

Plusieurs relevés peuvent exister pour une même année.

Exemple :

```text
2007 — Début d'été
2007 — Guérilla contre Cronos
2007 — Avant le bain dans le Styx
2007 — Après le bain dans le Styx
2007 — Bataille de Manhattan
2007 — Après Manhattan
```

Le système doit permettre :

- L'affichage chronologique.
- La comparaison entre deux périodes.
- L'affichage de la dernière valeur connue.
- L'affichage du meilleur relevé annuel.
- L'affichage des maximums par caractéristique.
- L'affichage des moyennes annuelles.
- L'affichage des graphiques d'évolution.

Le meilleur relevé annuel et les maximums individuels par caractéristique doivent être distingués.

## 7.7. Armes et équipements

Créer un registre indépendant des armes et objets.

Chaque arme possède :

- Nom.
- Type.
- Matériau.
- Apparence.
- Description.
- Propriétés.
- Capacités spéciales.
- Limitations.
- Origine.
- Créateur.
- Date de création éventuelle.
- Statut.
- Historique des propriétaires.

Exemples :

- Cross Tail.
- Anaklusmos.
- Kataklysmos.
- Theos Kynigos.

Créer une table de possession permettant d'associer une arme à plusieurs propriétaires successifs.

Informations :

- Personnage.
- Arme.
- Date d'acquisition.
- Date de perte.
- Événement associé.
- Mode d'acquisition.
- Niveau de maîtrise.

L'acquisition d'une arme ne doit pas automatiquement modifier les statistiques du personnage.

## 7.8. Pouvoirs spéciaux

Créer un registre des pouvoirs.

Informations :

- Nom.
- Domaine.
- Description.
- Origine.
- Conditions d'utilisation.
- Limitations.
- Effets.
- Nature passive ou active.

Exemples :

- Hydromancie.
- Manipulation du sang.
- Manipulation de la Brume.
- Réflexes surnaturels.
- Perception des vibrations.
- Malédiction d'Achille.

Un même pouvoir peut être partagé par plusieurs personnages.

Créer une association personnage-pouvoir permettant de préciser :

- Date d'acquisition.
- Date d'éveil.
- Niveau de maîtrise.
- Restrictions individuelles.
- Évolution.
- Date de perte éventuelle.

## 7.9. Techniques secrètes

Chaque technique doit disposer d'une fiche structurée.

Informations :

- Nom.
- Description.
- Catégorie.
- Personnage utilisateur.
- Pouvoirs nécessaires.
- Armes nécessaires.
- Rang éventuel.
- Date de première maîtrise.
- Date de première utilisation.
- Chapitre de première apparition.
- Effets.
- Conditions.
- Limitations.
- Contrecoups.
- Niveau de dangerosité.
- Statut.

Catégories possibles :

- Technique martiale.
- Technique élémentaire.
- Technique défensive.
- Technique offensive.
- Technique de déplacement.
- Technique de soutien.
- Technique interdite.
- Technique ultime.
- Technique combinée.

Une technique peut être utilisée par plusieurs personnages.

Une technique combinée peut nécessiter la participation de plusieurs utilisateurs.

Les relations entre techniques, armes et pouvoirs doivent être matérialisées par des tables d'association.

## 7.10. Blessures et états physiques

Créer un registre des blessures.

Informations :

- Personnage blessé.
- Date.
- Événement.
- Chapitre.
- Type de blessure.
- Localisation.
- Gravité.
- Conséquences.
- Traitement.
- Date de guérison.
- Séquelles permanentes.
- Personnage ayant prodigué les soins.

Une blessure peut avoir un impact sur les relevés statistiques suivants, mais cet impact doit être explicitement renseigné.

## 7.11. Sauvetages

Créer une entité permettant d'enregistrer les sauvetages.

Informations :

- Personnage sauvé.
- Personnage sauveteur.
- Autres participants.
- Date.
- Événement.
- Chapitre.
- Nature du danger.
- Conséquences.

Un sauvetage doit automatiquement apparaître dans les fiches des personnages concernés.

# 8. Abécédaire biographique et psychologique

## 8.1. Structure normalisée

Chaque fiche biographique doit suivre l'ordre suivant :

1. Identité.
2. Origines et famille.
3. Apparence physique.
4. Personnalité.
5. Qualités.
6. Défauts.
7. Habitudes.
8. Centres d'intérêt.
9. Peurs.
10. Motivations.
11. Objectifs.
12. Faiblesses psychologiques.
13. Relations principales.
14. Évolution personnelle.
15. Événements déterminants.
16. Secrets.
17. Apparitions dans les chapitres.
18. Citations.
19. Intrigues personnelles.
20. Situation finale.

Les données communes avec le Bingo Book doivent être récupérées depuis les mêmes entités.

## 8.2. Apparence physique

Permettre de renseigner :

- Taille.
- Poids.
- Couleur des yeux.
- Couleur des cheveux.
- Morphologie.
- Signes distinctifs.
- Cicatrices.
- Style vestimentaire.
- Accessoires.
- Images de référence.

L'apparence doit pouvoir évoluer au cours du temps.

## 8.3. Personnalité

Permettre d'associer plusieurs traits de personnalité à un personnage.

Chaque trait peut posséder :

- Une catégorie.
- Une intensité facultative.
- Une date de début.
- Une date de fin.
- Une description.
- Un événement déclencheur.

## 8.4. Statistiques psychologiques

Prévoir un système configurable d'indicateurs psychologiques.

Indicateurs initiaux :

| Code | Indicateur |
|---|---|
| MAT | Maturité |
| STA | Stabilité émotionnelle |
| LEA | Leadership |
| INS | Insouciance |
| CFS | Confiance en soi |
| TRA | Charge traumatique |

Les valeurs sont comprises entre 0 et 100.

Ces statistiques doivent être facultatives et indépendantes des statistiques militaires.

Elles constituent des indicateurs narratifs, et non des évaluations médicales.

## 8.5. Évolution personnelle

Créer des entrées chronologiques contenant :

- Personnage.
- Date ou période.
- Description de l'évolution.
- Événement déclencheur.
- Conséquences.
- Chapitres associés.
- État émotionnel.
- Objectifs actuels.
- Évolution des motivations.

# 9. Gestion des relations entre personnages

## 9.1. Principe

Les relations doivent constituer un module central de l'application.

Une relation doit être enregistrée indépendamment des fiches individuelles.

Elle doit ensuite apparaître automatiquement dans les fiches des personnages concernés.

Une relation peut être :

- Symétrique.
- Asymétrique.
- Réciproque.
- Non réciproque.
- Secrète.
- Publique.
- Active.
- Rompue.
- Conflictuelle.
- Terminée.

## 9.2. Types de relations

Prévoir une liste configurable comprenant notamment :

- Parenté.
- Fraternité.
- Amitié.
- Amitié proche.
- Meilleur ami.
- Amour.
- Attirance.
- Relation amoureuse.
- Âme sœur.
- Rivalité.
- Hostilité.
- Haine.
- Mentorat.
- Alliance.
- Relation hiérarchique.
- Partenariat militaire.
- Protection.
- Dette.
- Trahison.
- Dépendance.
- Relation professionnelle.

Plusieurs types peuvent coexister entre deux personnages.

## 9.3. Indicateurs relationnels normalisés

Conserver le système établi :

| Code | Indicateur |
|---|---|
| ATT | Attachement |
| CON | Confiance |
| RES | Respect |
| LOY | Loyauté |
| TEN | Tension |
| AMO | Amour romantique |
| DEP | Dépendance |
| COM | Complémentarité |

Chaque indicateur est noté de 0 à 100.

Les indicateurs non renseignés doivent être considérés comme inconnus ou non applicables, et non comme égaux à zéro.

## 9.4. Relations directionnelles

Les sentiments de A envers B doivent être enregistrés séparément des sentiments de B envers A.

Exemple :

```text
Personnage A → Personnage B
ATT 95 · CON 90 · AMO 100

Personnage B → Personnage A
ATT 65 · CON 80 · AMO 20
```

Le système doit autoriser des valeurs différentes dans chaque direction.

La relation générale entre deux personnages ne doit être créée qu'une seule fois.

Les relevés directionnels doivent être associés à cette relation commune.

## 9.5. Historique relationnel

Chaque relevé relationnel doit contenir :

- Relation concernée.
- Personnage source.
- Personnage cible.
- Date.
- Période.
- Événement.
- ATT.
- CON.
- RES.
- LOY.
- TEN.
- AMO.
- DEP.
- COM.
- Description.
- Chapitres associés.
- Statut de validation.

Exemple de présentation :

```text
Connor Alatir → Luke Castellan

2004 — ATT 90 · CON 95 · RES 95 · LOY 90 · TEN 5.
Description de la relation.

2005 — Avant la défection.
ATT 95 · CON 95 · RES 95 · LOY 95 · TEN 10.

2005 — Après la défection.
ATT 75 · CON 10 · RES 40 · LOY 15 · TEN 90.
```

Les valeurs précédentes constituent uniquement un exemple de fonctionnement.

## 9.6. Événements relationnels

Permettre d'enregistrer :

- Première rencontre.
- Rapprochement.
- Déclaration.
- Mise en couple.
- Dispute.
- Réconciliation.
- Rupture.
- Trahison.
- Sauvetage.
- Décès.
- Séparation.
- Révélation.
- Rupture surnaturelle d'un lien.

Un événement relationnel peut concerner plusieurs personnages et plusieurs relations.

## 9.7. Graphe relationnel

Créer une visualisation interactive des relations.

Fonctionnalités :

- Personnages représentés par des nœuds.
- Relations représentées par des liens.
- Couleur selon le type de relation.
- Épaisseur selon un indicateur sélectionné.
- Flèches pour les relations directionnelles.
- Filtrage par année.
- Filtrage par chapitre.
- Filtrage par organisation.
- Filtrage par type de relation.
- Sélection d'un personnage central.
- Navigation vers les fiches individuelles.

Le graphe doit pouvoir être consulté à une date narrative précise.

Les relations futures ne doivent pas apparaître lorsque le filtre anti-spoiler est activé.

# 10. Gestion des manuscrits et des chapitres

## 10.1. Import des chapitres

L'utilisateur doit pouvoir importer un chapitre indépendamment du reste du livre.

Formats à prendre en charge :

- TXT.
- Markdown.
- DOCX.
- PDF.
- EPUB.
- HTML sécurisé.
- Saisie directe dans un éditeur.

Pour le MVP, privilégier TXT, Markdown et DOCX, puis ajouter les formats plus complexes.

Les fichiers PDF scannés doivent être identifiés comme nécessitant une reconnaissance de texte.

## 10.2. Formulaire d'import

Lors de l'import, l'utilisateur doit pouvoir sélectionner :

- Univers.
- Série.
- Livre ou tome.
- Partie.
- Sous-partie éventuelle.
- Numéro de chapitre.
- Titre.
- Date narrative.
- Point de vue.
- Fichier à importer.

Exemple :

```text
Série : Série X
Tome : 12
Partie : 1
Chapitre : 17
Fichier : Chapitre_17.docx
```

La plateforme doit associer automatiquement le chapitre à la bonne structure.

Elle ne doit pas recréer le livre ou la partie si ceux-ci existent déjà.

## 10.3. Import multiple

Permettre également :

- L'import de plusieurs chapitres simultanément.
- L'import d'une archive ZIP.
- L'import d'un livre complet.
- La détection assistée des titres et numéros de chapitres.
- La répartition manuelle des chapitres avant validation.
- La réorganisation par glisser-déposer.

Les imports ambigus doivent être soumis à validation.

## 10.4. Versions des chapitres

Chaque chapitre doit posséder un historique de versions.

Lorsqu'un chapitre existant est réimporté, proposer :

- Création d'une nouvelle version.
- Remplacement de la version courante avec conservation de l'ancienne.
- Création d'un nouveau chapitre.
- Annulation.

Ne jamais écraser définitivement une version sans confirmation.

Les annotations doivent être associées à une version précise du texte.

## 10.5. Assemblage du manuscrit

La plateforme doit automatiquement reconstituer le livre à partir des chapitres enregistrés.

L'ordre de lecture doit respecter :

1. L'ordre des parties.
2. L'ordre des sous-parties.
3. L'ordre des chapitres.

Fonctionnalités :

- Lecture chapitre par chapitre.
- Lecture continue.
- Table des matières automatique.
- Navigation vers le chapitre précédent ou suivant.
- Recherche dans le manuscrit.
- Sauvegarde de la progression de lecture.
- Export du livre assemblé.
- Export d'une partie.
- Export d'un chapitre.

# 11. Détection des personnages dans les chapitres

## 11.1. Objectif

Lorsqu'un chapitre est importé ou modifié, la plateforme doit analyser son contenu afin d'identifier les personnages susceptibles d'y apparaître.

Le système doit rechercher :

- Noms complets.
- Prénoms.
- Noms de famille.
- Surnoms.
- Alias.
- Titres.
- Noms de code.

## 11.2. Processus de détection

Le processus doit comprendre :

1. Extraction du texte.
2. Normalisation du texte pour la recherche.
3. Chargement du référentiel des personnages concernés.
4. Chargement des alias.
5. Recherche des occurrences.
6. Détection des ambiguïtés.
7. Création de suggestions d'annotations.
8. Validation par l'utilisateur.
9. Enregistrement des apparitions confirmées.
10. Mise à jour des registres.

## 11.3. Gestion des ambiguïtés

Le système ne doit pas attribuer automatiquement un nom ambigu à un personnage.

Exemple :

```text
Connor Alatir
Travis Alatir
```

Le terme « Alatir » peut désigner les deux personnages.

La plateforme doit alors :

- Analyser le contexte.
- Proposer les personnages possibles.
- Afficher un niveau de confiance.
- Demander une validation en cas d'incertitude.

Un prénom partagé par plusieurs personnages doit être traité de la même manière.

## 11.4. Intelligence artificielle facultative

Prévoir un module d'analyse sémantique facultatif permettant :

- La reconnaissance d'entités nommées.
- La résolution de coréférences.
- La détection des pronoms associés aux personnages.
- La détection de personnages non enregistrés.
- La classification des apparitions.
- La suggestion de relations.
- La suggestion d'événements.
- La génération de résumés.

L'IA ne doit jamais modifier silencieusement les données validées.

Toute information générée doit être présentée comme une suggestion.

Aucun manuscrit ne doit être transmis à un service d'IA externe sans autorisation explicite de l'utilisateur.

## 11.5. Personnages inconnus

Si un personnage non enregistré est détecté, proposer :

- Créer une nouvelle fiche.
- Associer le nom à un personnage existant.
- Ajouter un nouvel alias.
- Ignorer l'occurrence.
- Reporter la décision.

# 12. Lecture interactive des chapitres

## 12.1. Interface de lecture

Créer une interface dédiée à la consultation du manuscrit.

Organisation recommandée :

- Barre latérale gauche : table des matières.
- Zone centrale : contenu du chapitre.
- Barre latérale droite : personnages, événements et informations contextuelles.
- Barre supérieure : navigation, recherche et paramètres de lecture.

## 12.2. Annotations interactives

Chaque occurrence confirmée d'un personnage doit pouvoir être transformée en lien interactif.

Exemple :

```text
Connor rejoignit Travis près du bungalow Hermès.
```

Les noms Connor et Travis doivent être interactifs.

Au survol du nom, afficher une infobulle contenant :

- Nom complet.
- Portrait.
- Âge à la date du chapitre.
- Organisation ou bungalow.
- Parent divin, si applicable.
- Fonction.
- Rang actuel.
- Courte description.
- Relation éventuelle avec le personnage de point de vue.

Actions disponibles :

- Ouvrir la fiche biographique.
- Ouvrir le Bingo Book.
- Consulter les relations.
- Consulter les apparitions.
- Ouvrir une fiche rapide dans un panneau latéral.

Sur mobile, remplacer le survol par un appui.

## 12.3. Consultation sans quitter le chapitre

L'ouverture d'une fiche rapide ne doit pas faire perdre la position de lecture.

Prévoir un panneau latéral ou une fenêtre de consultation.

L'utilisateur doit pouvoir fermer la fiche et reprendre sa lecture exactement au même endroit.

## 12.4. Gestion des annotations

L'utilisateur doit pouvoir :

- Ajouter manuellement une annotation.
- Supprimer une annotation.
- Modifier le personnage associé.
- Annoter un surnom.
- Annoter une expression désignant un personnage.
- Confirmer toutes les occurrences non ambiguës.
- Ignorer une occurrence.
- Réanalyser le chapitre.

Les annotations doivent être stockées séparément du texte original.

Chaque annotation doit contenir :

- Version du chapitre.
- Position de début.
- Position de fin.
- Texte sélectionné.
- Personnage associé.
- Contexte textuel.
- Origine de la détection.
- Niveau de confiance.
- Statut de validation.

Utiliser des ancres textuelles et des identifiants de blocs pour faciliter la conservation des annotations lorsque le texte est modifié.

Les positions seules ne suffisent pas à garantir leur stabilité.

# 13. Registre des apparitions

## 13.1. Principe

Distinguer une occurrence textuelle d'une apparition narrative.

Un personnage peut être mentionné vingt fois dans un chapitre sans y être physiquement présent.

Inversement, un personnage peut apparaître physiquement sans que son nom soit explicitement écrit.

Créer deux entités distinctes :

- MentionOccurrence.
- CharacterAppearance.

## 13.2. Types d'apparitions normalisés

| Code | Type |
|---|---|
| P | Présence physique |
| D | Dialogue |
| POV | Point de vue narratif |
| C | Participation à un combat |
| M | Mention |
| F | Flashback |
| R | Rêve ou vision |
| L | Lettre ou message |
| I | Illustration ou photographie |

Une apparition peut posséder plusieurs types.

## 13.3. Importance narrative

| Niveau | Signification |
|---|---|
| 0 | Simple mention |
| 1 | Figuration |
| 2 | Intervention mineure |
| 3 | Rôle secondaire significatif |
| 4 | Rôle majeur |
| 5 | Personnage central |

## 13.4. Données d'une apparition

- Personnage.
- Chapitre.
- Types d'apparition.
- Importance narrative.
- Description du rôle.
- Scènes associées.
- Événements associés.
- Nombre d'occurrences textuelles.
- Statut de validation.
- Commentaires.

Le nombre d'occurrences doit être calculé automatiquement à partir des annotations confirmées.

L'importance narrative ne doit pas être déduite uniquement du nombre de mentions.

## 13.5. Liste des personnages d'un chapitre

Dans chaque chapitre, afficher automatiquement :

- Personnages principaux.
- Personnages secondaires.
- Personnages physiquement présents.
- Personnages uniquement mentionnés.
- Personnages de point de vue.
- Personnages participant aux combats.
- Personnages apparaissant dans un flashback.
- Personnages détectés mais non confirmés.

Chaque personnage doit être cliquable.

Afficher également le nombre de mentions et permettre de naviguer vers leurs occurrences dans le texte.

## 13.6. Registre individuel

Dans la fiche d'un personnage, afficher automatiquement :

| Tome | Partie | Chapitre | Date | Type | Importance | Événement |
|---|---|---|---|---|---|---|

Permettre le filtrage par :

- Série.
- Livre.
- Année.
- Type d'apparition.
- Importance.
- Organisation.
- Événement.

Afficher les statistiques suivantes :

- Première apparition.
- Dernière apparition.
- Nombre de chapitres.
- Nombre de mentions.
- Nombre de dialogues.
- Nombre de chapitres en POV.
- Nombre de combats.
- Nombre de chapitres centraux.
- Répartition des apparitions par tome.

# 14. Registre chronologique

## 14.1. Chronologie narrative

Créer une chronologie indépendante de l'ordre de publication et de l'ordre des chapitres.

Un chapitre peut raconter un événement antérieur ou postérieur à sa position dans le livre.

Le système doit distinguer :

- Ordre de lecture.
- Ordre de publication.
- Ordre chronologique des événements.
- Ordre des révélations au lecteur.

## 14.2. Dates narratives

Le système doit prendre en charge :

- Dates exactes.
- Années seules.
- Mois approximatifs.
- Saisons.
- Début ou fin d'année.
- Périodes.
- Dates inconnues.
- Calendriers fictifs.
- Événements relatifs à d'autres événements.

Exemples :

```text
2006 — Début d'été
2006 — Bataille du Labyrinthe
2007 — Guérilla contre Cronos
2007 — Avant le Styx
2007 — Après Manhattan
```

Ne pas inventer une date exacte lorsqu'une information n'est connue qu'à l'échelle d'une année ou d'une période.

Prévoir un ordre relatif explicite pour les événements dont la date exacte est inconnue.

## 14.3. Événements

Chaque événement doit posséder :

- Identifiant.
- Nom.
- Description.
- Catégorie.
- Date de début.
- Date de fin.
- Précision temporelle.
- Ordre relatif.
- Lieu.
- Personnages impliqués.
- Organisations impliquées.
- Chapitres associés.
- Conséquences.
- Événement parent éventuel.
- Statut de validation.

Catégories :

- Bataille.
- Combat.
- Rencontre.
- Décès.
- Naissance.
- Sauvetage.
- Acquisition d'une arme.
- Acquisition d'un pouvoir.
- Changement de rang.
- Blessure.
- Guérison.
- Défection.
- Nomination.
- Relation.
- Révélation.
- Déplacement.
- Événement politique.
- Événement surnaturel.

## 14.4. Participants

Créer une association événement-personnage.

Informations :

- Personnage.
- Événement.
- Rôle.
- Camp.
- Fonction.
- Actions principales.
- État avant.
- État après.
- Conséquences individuelles.

Un événement doit automatiquement apparaître dans les fiches des participants.

## 14.5. Visualisation

Prévoir :

- Une frise chronologique globale.
- Une frise par série.
- Une frise par livre.
- Une frise par personnage.
- Une frise par organisation.
- Une frise par relation.
- Une frise par intrigue.

Permettre de comparer plusieurs chronologies simultanément.

# 15. Consultation temporelle et protection contre les spoilers

## 15.1. Principe

La plateforme doit être capable de reconstruire l'état connu d'un personnage à une période donnée.

Exemple :

Lors de la lecture d'un chapitre situé en 2005, la fiche d'Edith Jackson ne doit pas automatiquement afficher Theos Kynigos, la malédiction d'Achille ou son rang X de 2008.

## 15.2. Modes de consultation

Prévoir trois modes.

### Mode auteur

Afficher toutes les informations, y compris les événements futurs, les secrets et les hypothèses.

### Mode chronologique

Afficher les informations correspondant à la date narrative sélectionnée.

### Mode lecteur

Afficher uniquement les informations révélées jusqu'au chapitre sélectionné dans l'ordre de lecture.

## 15.3. Date d'existence et date de révélation

Chaque information sensible doit pouvoir posséder :

- Une date de validité dans l'univers.
- Un chapitre de révélation au lecteur.
- Un niveau de confidentialité.

Exemple :

Un personnage peut posséder un pouvoir depuis 2004, mais celui-ci n'est révélé au lecteur qu'en 2007.

Le mode chronologique et le mode lecteur doivent donc produire des résultats différents.

# 16. Gestion des secrets et des connaissances

Créer un registre des secrets.

Informations :

- Nom du secret.
- Description.
- Personnages concernés.
- Date d'origine.
- Chapitre de révélation.
- Importance.
- Conséquences.
- Statut.

Créer une association secret-personnage.

Informations :

- Personnage.
- Secret.
- Date d'apprentissage.
- Moyen d'apprentissage.
- Chapitre associé.
- Niveau de connaissance.
- Information exacte ou erronée.
- Date de divulgation éventuelle.

Le système doit permettre de répondre aux questions suivantes :

- Qui connaît ce secret ?
- Depuis quand ?
- Qui ignore encore cette information ?
- Le personnage connaît-il réellement la vérité ?
- Le lecteur connaît-il déjà cette information ?

# 17. Gestion des intrigues

Créer une entité Intrigue.

Informations :

- Titre.
- Description.
- Type.
- Importance.
- Série.
- Livre.
- Intrigue parente.
- Chapitre d'introduction.
- Chapitre de résolution.
- Statut.
- Personnages impliqués.
- Événements associés.

Statuts :

- Prévue.
- Introduite.
- En développement.
- En suspens.
- Résolue.
- Abandonnée.

Afficher les intrigues dans les fiches des personnages concernés.

# 18. Recherche globale

## 18.1. Recherche de personnages

Permettre la recherche par :

- Prénom.
- Nom.
- Nom complet.
- Alias.
- Surnom.
- Organisation.
- Parent divin.
- Rang.
- Arme.
- Pouvoir.
- Technique.
- Statut.
- Livre.
- Série.
- Année.

La recherche doit être insensible à la casse et aux accents.

Elle doit prendre en charge les correspondances partielles et les fautes de frappe raisonnables.

## 18.2. Recherche dans les manuscrits

Permettre de rechercher :

- Un mot.
- Une expression.
- Un dialogue.
- Un personnage.
- Un lieu.
- Un événement.
- Une technique.
- Une arme.

Afficher :

- Série.
- Livre.
- Partie.
- Chapitre.
- Extrait correspondant.
- Position dans le texte.
- Lien vers l'occurrence.

## 18.3. Recherche avancée

Exemples de requêtes :

- Tous les personnages du bungalow Hermès en 2006.
- Tous les personnages de rang S+ en 2007.
- Tous les personnages sauvés par Edith Jackson.
- Tous les chapitres dans lesquels Connor et Travis apparaissent ensemble.
- Tous les personnages ayant participé à Manhattan et survécu.
- Toutes les techniques utilisant une arme donnée.
- Toutes les relations dont la confiance a diminué de plus de 50 points.
- Tous les personnages décédés entre deux événements.

Utiliser PostgreSQL Full Text Search et pg_trgm pour la première version.

# 19. Statistiques et tableaux de bord

## 19.1. Statistiques militaires

Afficher :

- Nombre de personnages par rang.
- Nombre de rangs S et S+ par année.
- Nombre de rangs S et S+ par bungalow.
- Nombre de rangs X.
- Moyenne des statistiques par année.
- Moyenne des statistiques par organisation.
- Classement par caractéristique.
- Classement par moyenne.
- Progression individuelle.
- Progression collective.
- Nombre de combattants actifs.
- Nombre de blessés.
- Nombre de décès.
- Nombre de départs.
- Nombre de défections.

Permettre de choisir la méthode de calcul :

- Dernier relevé connu.
- Meilleur relevé annuel.
- Tous les relevés.
- Relevé associé à un événement.
- Relevé correspondant à une date.

Distinguer les rangs S stricts des rangs S+ et proposer également un total S ou supérieur.

Ne pas compter plusieurs fois un même personnage dans une statistique annuelle portant sur les effectifs.

## 19.2. Statistiques narratives

Afficher :

- Nombre de personnages par livre.
- Nombre de personnages par chapitre.
- Personnages les plus présents.
- Personnages les plus mentionnés.
- Personnages les moins exploités.
- Répartition des POV.
- Nombre de chapitres par personnage.
- Nombre de chapitres sans apparition d'un personnage principal.
- Évolution de l'importance narrative.
- Nombre de mots par chapitre.
- Nombre de mots par livre.
- Progression de rédaction.

## 19.3. Statistiques relationnelles

Afficher :

- Nombre de relations par personnage.
- Répartition des types de relations.
- Évolution de la confiance.
- Évolution de l'attachement.
- Relations rompues.
- Relations asymétriques.
- Relations les plus conflictuelles.
- Évolution du réseau relationnel.

# 20. Détection des incohérences narratives

Créer un moteur de règles permettant de détecter les incohérences potentielles.

Exemples :

- Personnage physiquement présent après son décès.
- Âge incompatible avec la chronologie.
- Arme utilisée avant son acquisition.
- Technique utilisée avant sa maîtrise.
- Personnage connaissant un secret avant de l'avoir appris.
- Fonction de commandement incompatible avec les dates renseignées.
- Blessure oubliée dans un chapitre suivant.
- Présence simultanée dans des lieux incompatibles.
- Rang incohérent avec l'historique enregistré.
- Relation affichée avant la première rencontre.
- Chapitre associé au mauvais livre.
- Personnage mentionné mais absent du registre des apparitions.
- Doublon de personnage.
- Alias ambigu.
- Événement sans date ni position relative.

Les incohérences doivent être présentées comme des alertes à examiner.

Elles ne doivent pas empêcher systématiquement l'enregistrement.

Des exceptions doivent pouvoir être justifiées, notamment pour les flashbacks, résurrections, visions, voyages temporels et autres particularités de l'univers.

# 21. Statut et provenance des informations

Chaque information narrative importante doit pouvoir posséder un statut.

| Statut | Signification |
|---|---|
| Confirmé | Information officiellement validée |
| Provisoire | Information susceptible d'évoluer |
| Hypothèse | Possibilité envisagée |
| Suggestion IA | Information générée automatiquement |
| À vérifier | Information nécessitant une vérification |
| Rejeté | Information non retenue |
| Inconnu | Information non déterminée |

Prévoir également :

- Source.
- Chapitre source.
- Version du chapitre.
- Extrait justificatif.
- Auteur de la modification.
- Date de modification.
- Commentaire de validation.

Une suggestion ne doit jamais être présentée comme un fait confirmé.

# 22. Modèle de données relationnel

## 22.1. Gestion des utilisateurs

| Table | Fonction |
|---|---|
| users | Comptes utilisateurs |
| workspaces | Espaces de travail |
| workspace_members | Utilisateurs et permissions |
| sessions | Sessions d'authentification |
| invitations | Invitations à collaborer |

## 22.2. Structure littéraire

| Table | Fonction |
|---|---|
| universes | Univers |
| series | Séries |
| books | Livres et tomes |
| parts | Parties et sous-parties |
| chapters | Chapitres |
| chapter_versions | Versions des chapitres |
| chapter_files | Fichiers originaux |
| reading_progress | Progression de lecture |
| scenes | Scènes narratives facultatives |

## 22.3. Personnages

| Table | Fonction |
|---|---|
| characters | Identité unique |
| character_aliases | Alias et surnoms |
| character_series | Associations aux séries |
| character_books | Associations aux livres |
| character_status_history | Historique des statuts |
| character_appearances_physical | Évolution physique |
| personality_traits | Référentiel des traits |
| character_traits | Traits individuels |
| character_development | Évolution personnelle |
| character_images | Images de référence |
| character_family_links | Liens familiaux structurés |

## 22.4. Bingo Book

| Table | Fonction |
|---|---|
| organizations | Organisations et bungalows |
| organization_memberships | Appartenances temporelles |
| command_positions | Fonctions de commandement |
| ranking_systems | Systèmes de classement |
| ranks | Référentiel des rangs |
| character_rank_history | Historique des rangs |
| combat_statistics | Relevés FOR, VIT, TEC, POU, END |
| weapons | Armes et équipements |
| weapon_ownership | Historique de possession |
| powers | Référentiel des pouvoirs |
| character_powers | Pouvoirs individuels |
| techniques | Techniques secrètes |
| technique_users | Utilisateurs des techniques |
| technique_weapons | Armes nécessaires |
| technique_powers | Pouvoirs nécessaires |
| specialties | Référentiel des spécialités |
| character_specialties | Spécialités individuelles |
| injuries | Blessures |
| injury_treatments | Soins |
| rescues | Sauvetages |
| rescue_participants | Participants aux sauvetages |

## 22.5. Psychologie et relations

| Table | Fonction |
|---|---|
| psychological_indicators | Référentiel des indicateurs |
| psychological_snapshots | Relevés psychologiques |
| psychological_values | Valeurs des indicateurs |
| relationships | Relations entre deux personnages |
| relationship_types | Types de relations |
| relationship_type_history | Évolution des types |
| relationship_snapshots | Relevés directionnels |
| relationship_events | Événements relationnels |

## 22.6. Chapitres et apparitions

| Table | Fonction |
|---|---|
| character_appearances | Apparitions narratives |
| appearance_types | Référentiel des types |
| character_appearance_types | Types associés aux apparitions |
| mention_occurrences | Occurrences textuelles |
| detection_candidates | Suggestions de détection |
| chapter_pov | Points de vue |
| quotations | Citations et dialogues |

## 22.7. Chronologie et narration

| Table | Fonction |
|---|---|
| narrative_dates | Dates et périodes narratives |
| events | Événements |
| event_participants | Personnages participants |
| event_organizations | Organisations participantes |
| event_chapters | Chapitres associés |
| locations | Lieux |
| location_history | Historique des lieux |
| plotlines | Intrigues |
| plotline_characters | Personnages impliqués |
| plotline_events | Événements associés |
| secrets | Secrets |
| character_knowledge | Connaissances individuelles |
| continuity_alerts | Alertes d'incohérence |
| audit_logs | Historique des modifications |

## 22.8. Contraintes de normalisation

Respecter les règles suivantes :

- Identifiants UUID pour les entités principales.
- Clés étrangères explicites.
- Contraintes d'unicité sur les associations.
- Aucune liste d'identifiants stockée sous forme de texte.
- Aucune colonne contenant plusieurs valeurs séparées par des virgules.
- Aucune duplication des informations d'identité.
- Aucune colonne spécifique à une année.
- Aucune colonne spécifique à un personnage.
- Tables d'association pour les relations N-N.
- Historisation des informations temporelles.
- Distinction entre données inconnues et valeurs nulles au sens numérique.
- Suppression logique pour les entités principales.
- Transactions pour les opérations complexes.
- Index sur les clés étrangères et champs de recherche.

Pour les systèmes personnalisables, prévoir des référentiels d'indicateurs et des tables de valeurs typées.

Les cinq caractéristiques militaires et les huit indicateurs relationnels doivent rester disponibles comme systèmes normalisés initiaux.

# 23. API REST

Créer des endpoints documentés et sécurisés.

## 23.1. Authentification

```text
POST   /api/auth/register
POST   /api/auth/login
POST   /api/auth/logout
POST   /api/auth/refresh
POST   /api/auth/password-reset
GET    /api/auth/me
```

## 23.2. Univers et livres

```text
GET    /api/universes
POST   /api/universes
GET    /api/universes/{id}

GET    /api/series/{id}
GET    /api/series/{id}/books
GET    /api/series/{id}/characters

GET    /api/books/{id}
GET    /api/books/{id}/parts
GET    /api/books/{id}/chapters
GET    /api/books/{id}/characters
```

## 23.3. Personnages

```text
GET    /api/characters
POST   /api/characters
GET    /api/characters/{id}
PATCH  /api/characters/{id}
DELETE /api/characters/{id}

GET    /api/characters/{id}/bingo-book
GET    /api/characters/{id}/biography
GET    /api/characters/{id}/statistics
GET    /api/characters/{id}/relationships
GET    /api/characters/{id}/appearances
GET    /api/characters/{id}/timeline
GET    /api/characters/{id}/weapons
GET    /api/characters/{id}/powers
GET    /api/characters/{id}/techniques
```

## 23.4. Chapitres

```text
POST   /api/chapters/import
GET    /api/chapters/{id}
PATCH  /api/chapters/{id}
GET    /api/chapters/{id}/versions
GET    /api/chapters/{id}/characters
GET    /api/chapters/{id}/mentions
GET    /api/chapters/{id}/events

POST   /api/chapters/{id}/analyze
POST   /api/chapters/{id}/mentions
POST   /api/chapters/{id}/appearances
```

## 23.5. Relations et événements

```text
GET    /api/relationships
POST   /api/relationships
GET    /api/relationships/{id}
POST   /api/relationships/{id}/snapshots
GET    /api/relationships/{id}/history

GET    /api/events
POST   /api/events
GET    /api/events/{id}
GET    /api/events/{id}/participants
```

## 23.6. Recherche et statistiques

```text
GET    /api/search
GET    /api/search/characters
GET    /api/search/manuscripts
GET    /api/statistics/military
GET    /api/statistics/narrative
GET    /api/statistics/relationships
GET    /api/timeline
GET    /api/continuity-alerts
```

Prévoir des paramètres de filtrage contextuels :

```text
?universe_id=...
?series_id=...
?book_id=...
?as_of=...
?chapter_id=...
?view_mode=author
?view_mode=reader
```

Tous les endpoints doivent appliquer les permissions de l'utilisateur.

# 24. Import des abécédaires existants

La plateforme doit permettre d'importer des fiches personnages déjà rédigées.

Formats :

- Markdown.
- TXT.
- DOCX.
- PDF.
- CSV.
- XLSX.
- JSON.

Prévoir un assistant d'import capable d'identifier les rubriques normalisées :

```text
Nom du personnage
Bungalow
Parent divin
Commandement
Rang
Arme
Spécialité
Pouvoirs spéciaux
Techniques secrètes
Évolution chronologique
FOR
VIT
TEC
POU
END
État
Rôle
```

Le système doit proposer un aperçu des données extraites avant leur insertion.

Il doit notamment permettre de convertir les fiches du Bingo Book existant en données structurées.

Les informations ambiguës ou non reconnues doivent être signalées.

Les statistiques originales ne doivent jamais être modifiées silencieusement pendant l'import.

# 25. Exports

Permettre les exports suivants :

- Fiche individuelle PDF.
- Fiche individuelle Markdown.
- Bingo Book complet PDF.
- Bingo Book par ordre alphabétique.
- Abécédaire biographique.
- Registre relationnel.
- Registre chronologique.
- Registre des apparitions.
- Livre assemblé.
- Chapitre individuel.
- Statistiques Excel.
- Données CSV.
- Données JSON.
- Sauvegarde complète d'un univers.

L'utilisateur doit pouvoir choisir le périmètre :

- Univers.
- Série.
- Livre.
- Partie.
- Chapitre.
- Personnage.
- Organisation.
- Période.

Les exports doivent respecter la structure normalisée des fiches.

# 26. Design et expérience utilisateur

## 26.1. Style général

L'application doit présenter une interface moderne, sobre et professionnelle.

S'inspirer des principes ergonomiques des applications de documentation, des encyclopédies interactives et des logiciels de gestion de connaissances.

Prévoir :

- Mode clair.
- Mode sombre.
- Navigation latérale.
- Fil d'Ariane.
- Recherche globale.
- Onglets.
- Filtres.
- Tableaux triables.
- Graphiques.
- Frises chronologiques.
- Panneaux latéraux.
- Fenêtres de consultation rapide.

## 26.2. Page personnage

En-tête :

- Portrait.
- Nom.
- Alias.
- Âge.
- Organisation.
- Rang.
- Statut.
- Livres concernés.

Onglets :

- Vue générale.
- Biographie.
- Bingo Book.
- Statistiques.
- Relations.
- Chronologie.
- Apparitions.
- Armes.
- Pouvoirs.
- Techniques.
- Blessures.
- Secrets.
- Intrigues.
- Historique.

Un sélecteur temporel doit permettre de consulter la fiche à différentes périodes.

## 26.3. Abécédaires

Prévoir :

- Navigation alphabétique de A à Z.
- Recherche instantanée.
- Tri par prénom ou nom.
- Affichage sous forme de liste.
- Affichage sous forme de tableau.
- Affichage sous forme de fiches.
- Filtres combinables.
- Comparaison de personnages.

L'ordre alphabétique par prénom doit être disponible afin de reproduire l'organisation du Bingo Book existant.

# 27. Sécurité et confidentialité

L'application doit garantir :

- Isolation des espaces de travail.
- Contrôle des permissions côté serveur.
- Protection contre les injections SQL.
- Protection contre les attaques XSS.
- Protection CSRF lorsque nécessaire.
- Validation des fichiers uploadés.
- Limitation de taille des fichiers.
- Assainissement du HTML importé.
- Protection contre les fichiers malveillants.
- Limitation des tentatives de connexion.
- Journalisation des opérations sensibles.
- Sauvegardes régulières.
- Chiffrement des communications HTTPS.
- Gestion sécurisée des secrets techniques.

Les manuscrits doivent être privés par défaut.

Aucune publication publique ne doit être activée automatiquement.

# 28. Performance et évolutivité

L'application doit être conçue pour supporter au minimum, par espace de travail :

- 100 séries.
- 1 000 livres.
- 10 000 personnages.
- 50 000 chapitres.
- 1 000 000 d'occurrences textuelles.
- Plusieurs centaines de milliers de relevés historiques.

Ces valeurs constituent des objectifs de dimensionnement, à valider par des tests de charge.

Prévoir :

- Pagination côté serveur.
- Chargement progressif.
- Indexation PostgreSQL.
- Recherche optimisée.
- Mise en cache.
- Traitement asynchrone des imports.
- Traitement asynchrone de l'analyse des chapitres.
- Prévention des requêtes N+1.
- Optimisation des graphes relationnels.
- Gestion des erreurs de traitement.

# 29. Tests et critères d'acceptation

## 29.1. Tests techniques

Mettre en place :

- Tests unitaires.
- Tests d'intégration.
- Tests API.
- Tests de sécurité.
- Tests de migrations.
- Tests end-to-end.
- Tests de performance.

Utiliser Pytest pour le backend et Playwright pour les parcours utilisateurs.

## 29.2. Scénarios fonctionnels obligatoires

### Scénario 1 — Création d'une série

Un utilisateur crée un univers, une série, un tome et une partie.

La structure apparaît immédiatement dans sa bibliothèque.

### Scénario 2 — Personnage récurrent

Un utilisateur crée Connor Alatir et l'associe à cinq tomes.

Une seule fiche personnage existe.

Chaque tome affiche automatiquement Connor dans sa liste de personnages.

### Scénario 3 — Import d'un chapitre

Un utilisateur importe le chapitre 17 de la partie 1 du tome 12 de la série X.

Le chapitre apparaît au bon emplacement.

Le livre assemblé est automatiquement mis à jour.

### Scénario 4 — Détection des personnages

Un chapitre contient les noms Connor, Travis et Edith.

La plateforme propose les annotations correspondantes.

Après validation, les personnages sont accessibles depuis le texte et le registre du chapitre.

### Scénario 5 — Nom ambigu

Le texte contient uniquement « Alatir ».

La plateforme propose Connor et Travis sans attribuer automatiquement l'occurrence lorsque le contexte est insuffisant.

### Scénario 6 — Relation asymétrique

L'utilisateur crée une relation entre deux personnages avec des valeurs différentes dans chaque direction.

Les deux fiches affichent correctement leur perspective respective.

### Scénario 7 — Statistiques évolutives

L'utilisateur enregistre plusieurs relevés militaires en 2007.

Le Bingo Book affiche les relevés dans le bon ordre et calcule les moyennes.

### Scénario 8 — Statistiques exceptionnelles

L'utilisateur enregistre un relevé FOR 155, VIT 160, TEC 150, POU 190 et END 175 pour Edith Jackson.

Le système accepte ces valeurs si le système de classification de l'univers autorise le dépassement de 100.

### Scénario 9 — Consultation temporelle

L'utilisateur consulte Edith Jackson dans un chapitre de 2005.

Theos Kynigos, acquis en 2006, et la malédiction d'Achille, acquise en 2007, ne sont pas affichés en mode chronologique.

### Scénario 10 — Mise à jour d'un chapitre

L'utilisateur importe une nouvelle version d'un chapitre.

L'ancienne version reste disponible.

Les annotations sont réassociées lorsque cela est possible, et les annotations incertaines sont soumises à validation.

### Scénario 11 — Confidentialité

Un utilisateur tente d'accéder à un personnage appartenant à l'espace privé d'un autre utilisateur.

Le serveur refuse l'accès.

### Scénario 12 — Export du Bingo Book

L'utilisateur sélectionne une série et exporte son Bingo Book.

Le document respecte l'ordre alphabétique, la structure normalisée et les informations validées.

# 30. Plan de développement

## Phase 1 — Fondations

- Initialisation du projet.
- Docker Compose.
- PostgreSQL.
- Backend FastAPI.
- Frontend Next.js.
- Authentification.
- Espaces de travail.
- Gestion des permissions.
- Migrations.

## Phase 2 — Bibliothèque littéraire

- Univers.
- Séries.
- Livres indépendants.
- Tomes.
- Parties.
- Chapitres.
- Navigation hiérarchique.

## Phase 3 — Référentiel des personnages

- Création et modification des personnages.
- Alias.
- Associations aux livres.
- Associations aux séries.
- Recherche.
- Abécédaire alphabétique.

## Phase 4 — Bingo Book

- Organisations.
- Commandement.
- Rangs.
- Statistiques militaires.
- Armes.
- Pouvoirs.
- Techniques.
- Blessures.
- Sauvetages.
- Génération des fiches normalisées.

## Phase 5 — Manuscrits

- Import des chapitres.
- Extraction du texte.
- Éditeur.
- Versions.
- Assemblage des livres.
- Interface de lecture.

## Phase 6 — Lecture interactive

- Détection des personnages.
- Alias.
- Gestion des ambiguïtés.
- Annotations.
- Infobulles.
- Fiches rapides.
- Registre des apparitions.

## Phase 7 — Biographie et relations

- Abécédaire biographique.
- Personnalité.
- Statistiques psychologiques.
- Relations directionnelles.
- Historique relationnel.
- Graphe interactif.

## Phase 8 — Chronologie

- Dates narratives.
- Événements.
- Participants.
- Frises chronologiques.
- Consultation temporelle.
- Protection contre les spoilers.

## Phase 9 — Gestion narrative avancée

- Secrets.
- Connaissances.
- Intrigues.
- Détection des incohérences.
- Suggestions intelligentes.

## Phase 10 — Finalisation

- Tableaux de bord.
- Exports.
- Import des anciens abécédaires.
- Optimisation.
- Tests de charge.
- Sécurisation.
- Documentation.
- Déploiement.

# 31. Livrables attendus

Le développement doit produire :

- Code source frontend.
- Code source backend.
- Modèles SQLAlchemy.
- Migrations Alembic.
- Schéma relationnel.
- Diagramme d'entités-relations.
- Documentation API.
- Documentation d'installation.
- Documentation utilisateur.
- Dockerfiles.
- Docker Compose.
- Fichier .env.example.
- Jeux de données de démonstration.
- Tests automatisés.
- Scripts de sauvegarde.
- Scripts de restauration.
- Procédure de déploiement.
- README complet.

# 32. Instructions spécifiques pour l'IA de développement

Agir comme un architecte logiciel senior et un développeur full-stack expérimenté.

Avant de générer le code :

1. Analyser l'intégralité du cahier des charges.
2. Identifier les ambiguïtés fonctionnelles.
3. Présenter l'architecture technique.
4. Concevoir le modèle de données relationnel.
5. Produire le diagramme d'entités-relations.
6. Définir les contraintes d'intégrité.
7. Définir les contrats API.
8. Présenter l'arborescence du projet.
9. Définir le périmètre du MVP.
10. Présenter le plan d'implémentation.

Développer ensuite le projet progressivement, module par module.

Contraintes impératives :

- Ne pas créer de données fictives dans les projets réels de l'utilisateur.
- Isoler les données de démonstration.
- Ne pas simplifier arbitrairement le modèle relationnel.
- Ne pas remplacer les tables d'association par des listes JSON.
- Ne pas dupliquer les personnages entre les livres.
- Ne pas écraser l'historique des statistiques.
- Ne pas confondre date narrative et date de création informatique.
- Ne pas confondre mention et apparition.
- Ne pas confondre relation et sentiment directionnel.
- Ne pas confondre rang militaire et moyenne statistique.
- Ne pas imposer un plafond universel de 100 aux statistiques militaires.
- Ne pas inventer de dates précises lorsque les dates sont inconnues.
- Ne pas transformer une suggestion IA en information confirmée.
- Ne pas exposer les manuscrits à des services externes sans consentement.
- Ne pas produire uniquement des maquettes d'interface.
- Implémenter les fonctionnalités avec une persistance réelle en base de données.
- Ajouter les tests au fur et à mesure.
- Documenter les décisions architecturales.

Chaque phase doit produire une application exécutable et testable avant de passer à la suivante.

L'application finale doit constituer un véritable système de gestion d'univers littéraires, et non un simple éditeur de texte ou un ensemble de fiches indépendantes.