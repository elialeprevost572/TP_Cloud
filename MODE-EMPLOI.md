# Mode d'emploi : lancer LUM et faire les tests visuels

Tout se lance depuis la racine du dépôt (`TP_Cloud/`), dans un terminal.

## 1. Avant la première fois

Vérifier les outils (une fois pour toutes) :

```sh
docker --version     # Docker Desktop doit être ouvert (icône de la baleine active)
java -version        # 21 ou plus
mvn -v               # 3.9 ou plus
node -v              # 20 ou plus
python3 --version    # 3.10 ou plus
```

## 2. Démarrer

```sh
scripts/dev.sh start
```

La commande prend environ 20 secondes (plus la première fois, le temps de compiler et d'installer). Elle se termine par :

```text
catalog     {"status":"UP",...}
characters  {"status":"UP",...}
analysis    {"status":"UP",...}
Interface : http://localhost:5173
```

Les trois lignes doivent afficher `UP`. Si l'application tourne déjà, la commande l'indique (« déjà lancé ») et ne relance rien.

## 3. Charger la démonstration (une seule fois)

```sh
python3 tools/seed_demo.py
```

Cette commande crée un univers, une série de 5 tomes, 10 personnages tirés du Bingo Book et 3 chapitres. Si la démo existe déjà, elle répond « rien à faire ».

## 4. Ouvrir l'application

Ouvrir **http://localhost:5173**, puis se connecter :

- adresse : `demo@lum.local`
- mot de passe : `demo-lum-2026`

## 5. Tests visuels

Suivre les étapes dans l'ordre : certaines (validation des noms) changent ce qu'on voit ensuite. Pour recommencer à zéro, voir la section 6.

### Bibliothèque

1. La page d'accueil montre l'univers **Colonie des Sang-Mêlé**, la série **Archives de la Colonie** et ses tomes 1 à 5.
   - Attendu : chaque tome affiche ses parties, chapitres et mots. « Tome 2 — 2005 » a 1 chapitre, « Tome 4 — 2007 » en a 2.
2. En bas de la page, le formulaire **Créer** ajoute un univers, une série ou un livre.
   - Attendu : un livre sans série apparaît sous **Livres indépendants**.

### Lecteur de chapitre

3. Ouvrir **Tome 2 — 2005**, puis le chapitre **La relève**.
4. Lire le code couleur des noms :

   | Aspect | Signification |
   | --- | --- |
   | souligné en pointillés | suggestion (un seul personnage possible) |
   | surligné orange | nom **ambigu** (plusieurs personnages possibles) |
   | surligné jaune | « à revoir » (annotation reprise d'une ancienne version) |
   | lien bleu souligné | mention confirmée |

   - Attendu : « Alatir » est **orange**, parce que Connor et Travis portent ce nom. Tous les autres noms sont en pointillés.
5. Cliquer sur **Alatir**.
   - Attendu : le panneau de droite propose Travis Alatir et Connor Alatir avec un pourcentage, la mention « rien n'est attribué sans votre choix », une liste « Autre personnage » et « Ce n'est pas un personnage ». Choisir l'un des deux.
6. Dans **Personnages du chapitre**, cliquer sur **Confirmer les … occurrence(s) non ambiguë(s)**.
   - Attendu : les noms deviennent des liens bleus et la liste des personnages se remplit avec leur nombre de mentions. « Christopher » est rattaché à Chris Rodriguez.
7. **Survoler** « Connor ».
   - Attendu : une infobulle donne son état **à la date du chapitre** (fin d'été 2005) : 13 ans, Hermès, chef de bungalow, rang **B**.
8. **Cliquer** sur un nom confirmé.
   - Attendu : la fiche rapide s'ouvre à droite. La fermer (✕) : la position de lecture n'a pas bougé.
   - **Clic droit** sur un nom confirmé : rouvre le choix du personnage pour le corriger.
9. **Sélectionner à la souris** un mot du texte, par exemple « frères ».
   - Attendu : un encadré **Annoter « … »** propose de le rattacher à un personnage.
10. En bas de la page : **Chapitre précédent / suivant**. Le sommaire du livre est dans la colonne de gauche.
11. Ouvrir **Tome 4 — 2007 → Le raid**.
    - Attendu : « Will Solace » et « William » sont tous deux reconnus comme William Solace.
    - Survoler Edith après confirmation : les infobulles sont datées de 2007.

### Nouvelle version d'un chapitre

12. Dans **Tome 2 — 2005**, onglet **Importer un chapitre**, choisir **Nouvelle version de : 1 — La relève**. Coller le texte du chapitre en modifiant seulement le premier paragraphe (par exemple, ajouter « Plus tard, » au début), puis **Importer**.
    - Attendu : le chapitre passe en version 2.
    - Dans le lecteur, les validations des paragraphes inchangés sont conservées. Celles du paragraphe modifié sont en **jaune** (à revoir) ou de nouveau en suggestion.

### Import d'un nouveau chapitre

13. Onglet **Importer un chapitre**, choisir **Nouveau chapitre**. Remplir un titre, une **année narrative** (par exemple 2006) et un **moment**, puis coller un texte contenant des noms (« Connor », « Edith », « Alatir »…) ou choisir un fichier `.txt` / `.md`.
    - Attendu : le chapitre apparaît avec « Analyse en attente », puis, quelques secondes plus tard, avec son nombre d'occurrences.

### Personnages

14. Menu **Personnages** : l'abécédaire, groupé par lettre du **prénom**.
    - Essayer la barre de lettres, **Tri : par nom**, et **Affichage : tableau / fiches**.
15. **Recherche** sans accents ni majuscules.
    - Attendu : `amelie` trouve Amélie Brooks, `will` trouve William Solace, `christopher` trouve Chris Rodriguez.
16. Ouvrir **Edith Jackson**.
    - Attendu : l'en-tête affiche rang **X**, Poséidon, 5 livres. L'onglet **Bingo Book** montre les rubriques numérotées dans l'ordre normalisé, de « 1. Nom du personnage » à « 14. Défection, départ ou décès ». Cocher **Afficher les rubriques vides** fait apparaître les 14.
    - Theos Kynigos porte l'étiquette **à vérifier** : le PDF lui donne deux dates.
17. **Consulter à la date** : saisir `2005`.
    - Attendu : un bandeau « Mode chronologique » apparaît. Le rang devient **A**, et **Theos Kynigos** ainsi que la **malédiction d'Achille** disparaissent.
    - Saisir `2007` avec le moment **Manhattan** : la malédiction d'Achille réapparaît et le rang est S+.
    - **Mode auteur** remet tout.
18. Onglet **Statistiques**.
    - Attendu : le graphique d'évolution dépasse 100 en 2007–2008. On y voit aussi le tableau des moyennes annuelles avec le meilleur relevé de chaque année, et les maximums par caractéristique.
19. Onglets **Apparitions** (après l'étape 6) et **Chronologie**.
    - Apparitions : un chapitre par ligne. Les lettres P, D, POV, C… se cochent : la mention dans le texte ne vaut pas présence. L'importance va de 0 à 5.
    - Chronologie : rangs, relevés, sauvetages et décès dans l'ordre du récit.
20. Onglet **Noms et alias** : ajouter un surnom, puis revenir à un chapitre et cliquer sur **Réanalyser le chapitre**.
    - Attendu : le surnom est détecté s'il figure dans le texte.
21. Ouvrir **Aidan Khan**.
    - Attendu : le statut est « décédé », et la rubrique 14 montre le décès à Manhattan avec la proposition narrative. Il a été sauvé par Edith (rubrique 13). Sur la fiche d'Edith, ce même sauvetage apparaît dans l'autre sens.

### Réglages et export

22. Menu **Rangs et statistiques**.
    - Attendu : l'échelle va de D- à X. Ajouter un rang `A++` **juste après** `A+` : il s'insère entre A+ et S-. Cliquer sur un rang le renomme, et × le supprime (refusé s'il est déjà utilisé).
23. **Bibliothèque → Exporter le Bingo Book (Markdown)** sur la série, ou **Exporter (Markdown)** sur une fiche.
    - Attendu : un fichier `.md` trié par prénom, avec les fiches dans l'ordre normalisé.
24. **Mode clair / sombre** dans la colonne de gauche.

### Isolation entre comptes

25. **Se déconnecter**, puis **Pas encore de compte ? En créer un**.
    - Attendu : le nouveau compte voit une bibliothèque vide et aucun des personnages de la démo.

### Panne simulée (facultatif)

26. Dans le terminal, arrêter le service d'analyse :

    ```sh
    kill $(cat .run/analysis.pid)
    ```

    Importer un chapitre (étape 13).
    - Attendu : l'import réussit, le chapitre reste **Analyse en attente** et le lecteur affiche un bandeau orange, mais le texte reste lisible.

    Relancer :

    ```sh
    scripts/dev.sh start
    ```

    - Attendu : seul `analysis` redémarre. En une vingtaine de secondes, le chapitre est analysé, sans rien recharger à la main.

## 6. Recommencer, arrêter

| Je veux… | Commande |
| --- | --- |
| Voir si tout tourne | `scripts/dev.sh status` |
| Arrêter (les données sont conservées) | `scripts/dev.sh stop` |
| Revenir à une démo neuve (**efface toutes les données locales**) | `scripts/dev.sh reset` (demande confirmation) |
| Relancer après une modification du code Java | `scripts/dev.sh stop && REBUILD=1 scripts/dev.sh start` |

Le front se recharge tout seul quand on modifie `frontend/src`.

## 7. En cas de problème

| Symptôme | Cause probable | Que faire |
| --- | --- | --- |
| `Cannot connect to the Docker daemon` | Docker Desktop fermé | L'ouvrir, attendre que la baleine soit stable, relancer `scripts/dev.sh start` |
| Un service n'est pas `UP` | Démarrage raté (port pris, base absente) | Lire `.run/catalog.log` (ou `characters`, `analysis`) |
| `Port 5173 is in use` ou port 808x occupé | Une ancienne instance tourne encore | `lsof -nP -iTCP:5173 -sTCP:LISTEN` pour trouver le processus, puis l'arrêter |
| Renvoyé vers la page de connexion | `catalog` a redémarré : les sessions sont réinitialisées | Se reconnecter (comportement normal en local) |
| Un chapitre reste « Analyse en attente » | `analysis` arrêté | `scripts/dev.sh status`, puis `scripts/dev.sh start` |
| Un nom attendu n'est pas détecté | L'alias n'existe pas | Onglet **Noms et alias**, ajouter l'alias, puis **Réanalyser le chapitre** |
| Page blanche ou bouton sans effet | Erreur dans le navigateur | Ouvrir la console du navigateur (Cmd+Option+J dans Chrome) et noter le message |

En cas d'anomalie visuelle, une capture d'écran avec l'adresse de la page et le message éventuel suffit pour la corriger.
