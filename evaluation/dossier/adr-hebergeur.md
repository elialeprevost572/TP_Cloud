# ADR 0000 : héberger le projet chez OVHcloud

> À copier dans `docs/adr/0000-hebergeur.md`. Une page. Remplacez chaque ligne en italique.

- **Statut :** accepté (choix imposé)
- **Date :**
- **Décideurs :** *qui décide réellement ? Si ce n'est pas vous, dites-le*

## Contexte

*Contrainte imposée par le module. Besoins de **votre** sujet : nature des données, utilisateurs, disponibilité attendue, budget, compétences du groupe.*

## Décision

*Une phrase : fournisseur, région, mode de déploiement de la région (une ou trois zones), type de services utilisés.*

## Comparaison

*Même imposé, le choix se compare. Deux autres options au moins, dont une européenne ou l'auto-hébergement. Une source datée pour chaque affirmation.*

| Critère | Poids pour notre sujet | OVHcloud | Option B : … | Option C : … | Source, date |
| --- | --- | --- | --- | --- | --- |
| Droit applicable, localisation des données | | | | | |
| Certifications utiles à nos données (service par service) | | | | | |
| Services managés nécessaires | | | | | |
| Coût mensuel estimé | | | | | |
| Réversibilité (standards, export des données) | | | | | |
| Compétences du groupe | | | | | |

## Si nous avions eu le choix

*Aurait-on pris la même décision ? Répondez franchement, à partir du tableau.*

## Conséquences

- **Positives :**
- **Négatives (ce que nous acceptons) :**
- **Dépendance au fournisseur :** *quelles briques sont standard (OpenStack, Kubernetes, S3, PostgreSQL), lesquelles sont propres à OVHcloud, et que faudrait-il réécrire pour partir ?*
- **À revoir si :** *par exemple : données réelles de santé, besoin d'un service absent du catalogue…*
