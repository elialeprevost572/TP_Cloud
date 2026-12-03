# Registre de lecture

Importe un livre au format texte et saisis les noms des personnages et consulte leurs mentions, les chapitres où ils apparaissent et un extrait par chapitre. Chaque livre a son propre index.

## Démarrage

Installer Go, Make et GCC. Depuis `projet/` :

```sh
make test
make run
```

Ouvrir http://localhost:8080. Go sert les pages Templ. Alpine.js gère les filtres et Tailwind CSS met en forme les pages. Pour le développement, les deux bibliothèques sont chargées depuis un CDN avec des versions fixées. Le formulaire et la lecture de l’index fonctionnent aussi en HTML sans JavaScript.

`make run` charge `.env` s’il existe. Copier `.env.example` pour personnaliser `HTTP_ADDR` et `DATABASE_DSN`. Le serveur applique la migration SQLite au démarrage. Si une base de la version précédente existe, ses personnages et apparitions sont repris dans le livre « Registre précédent ». Par défaut, les données sont dans `registre.db`.

Les sources générées sont incluses. Après une modification de SQL ou des vues, lancer `make generate`. La cible installe sqlc et Templ dans `./bin/` si nécessaire. Pour compiler la version de sqlc épinglée, utiliser Go 1.26 ou plus récent.

## Importer

Coller le texte du livre et mettre chaque titre de chapitre sur une ligne séparée. Exemples de titres : `Chapitre 1`, `Chapitre II — Le départ`, `Chapter 3`. Un texte sans en-tête forme un seul chapitre. Les chapitres sont indexés dans l’ordre du texte. Le corps d’une requête d’import est limité à 16 Mio.

Dans la bibliothèque, cliquer sur **Ajouter un livre** pour créer une fiche et importer le texte. Depuis la fiche, **Modifier le livre** change le titre, l’auteur ou remplace le texte, et **Supprimer le livre** ouvre une confirmation. **Gérer les personnages** ouvre une page dédiée où ajouter, renommer et supprimer chaque personnage individuellement. Le moteur cherche les noms entiers sans distinguer les majuscules des minuscules et garde un extrait par chapitre. Renommer un personnage ou remplacer le texte recalcule les apparitions. Cliquer sur **Lire le livre** pour accéder au texte intégral et à son sommaire. Les chapitres sont aussi accessibles depuis les mentions.

```sh
curl -H 'Content-Type: application/json' \
  -d '{"title":"Le départ","characters":"Louise, Armand","text":"Chapitre 1\nLouise rencontre Armand.\nChapitre 2\nLouise rentre."}' \
  http://localhost:8080/api/books
curl http://localhost:8080/api/books
curl http://localhost:8080/api/books/1
```

## Transformation prévue

**Bibliothèque** enregistre les livres et chapitres et publie les demandes d’analyse dans une file. **Analyse** consomme les demandes et produit les mentions détectées. **Index** maintient une vue consultable par livre. Pour la démo, arrêter Analyse, importer un livre et observer la demande en attente. Au redémarrage, la file se vide et l’index devient disponible.

Le [cahier des charges](../evaluation/cahier-des-charges.md) couvre aussi l’infrastructure OVHcloud, Terraform, MKS, Helm, la CI/CD et l’exploitation. Cette version est le monolithe de départ.
