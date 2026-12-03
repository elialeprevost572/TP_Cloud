# Récapitulatif de l'hébergement

> À copier dans `docs/hebergement.md`. Une personne qui ne connaît pas le projet doit pouvoir y répondre à « où est tel service, et qui s'en occupe ? ».

**Dernière mise à jour :** ____  **Vérifié avec :** `terraform state list` du ____

## 1. Vue d'ensemble

*Schéma : de l'utilisateur jusqu'aux données, avec la frontière entre public et privé. Mêmes noms que dans Terraform.*

| | |
| --- | --- |
| Fournisseur, projet | *OVHcloud, nom du projet* |
| Région, zones | |
| Environnements | *local, cloud…* |
| Point d'entrée | *nom DNS ou sortie Terraform ; pas d'IP en dur* |
| Code d'infrastructure, état distant | *dossier Terraform ; bucket* |

## 2. Où est quoi ?

Une ligne par composant, **y compris** ceux que l'on oublie : état Terraform, images, secrets, sauvegardes, DNS, journaux. Statut : `en place` ou `prévu`.

| Composant | Rôle | Service OVHcloud | Région / zone | Réseau (public, privé) | Managé ou auto-hébergé | Décrit dans | Statut |
| --- | --- | --- | --- | --- | --- | --- | --- |
| | | | | | | | |

## 3. Données

| Donnée | Où elle est stockée | Nature (synthétique, sensible demain ?) | Sauvegarde | Durée de conservation |
| --- | --- | --- | --- | --- |
| | | | | |

## 4. Qui gère quoi ?

| Couche | OVHcloud | Nous |
| --- | --- | --- |
| Matériel, hyperviseur | | |
| Système, nœuds, control plane | | |
| Base, broker | | |
| Application, données, accès | | |

## 5. Flux et accès

| Source | Destination | Port, protocole | Pourquoi | Règle (fichier) |
| --- | --- | --- | --- | --- |
| | | | | |

| Identité (utilisateur, compte de service) | Droits | Utilisée par | Où est le secret (jamais sa valeur) | Comment le révoquer |
| --- | --- | --- | --- | --- |
| | | | | |

## 6. Points de défaillance uniques

| Composant | S'il tombe… | Accepté, ou traité dans le PRA ? |
| --- | --- | --- |
| | | |
