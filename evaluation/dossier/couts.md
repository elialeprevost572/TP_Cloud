# Estimation des coûts

> À copier dans `docs/couts.md`, avec un lien depuis le `README` (CDC-13). Aucun prix de mémoire : source et date obligatoires.

**Prix relevés le :** ____  **Source (URL) :** ____  **Devise, HT ou TTC :** ____  **Base :** 730 h par mois

## 1. Hypothèses

*Région, durée d'utilisation, trafic sortant, volume de données, nombre de nœuds (minimum et maximum de l'autoscaling), jetons du modèle IA s'il y en a un.*

## 2. Détail

| Ressource (nom Terraform) | Quantité | Prix unitaire horaire | Par mois, allumé en continu | Pendant le module (heures réelles) |
| --- | --- | --- | --- | --- |
| | | | | |
| **Total** | | | | |

N'oubliez pas ce qui n'est pas une machine : gateway, IP flottante, load balancer, volumes, registry, stockage objet et ses anciennes versions, sauvegardes.

## 3. Scénarios

| Scénario | Coût mensuel | Ce qui change |
| --- | --- | --- |
| Détruit après chaque utilisation | | |
| Oublié pendant un mois | | |
| Charge maximale (autoscaling au plafond) | | |
| « Production » : plusieurs zones, base managée, sauvegardes hors région | | |

## 4. Estimé et réel

| Date | Estimé | Relevé dans le *Cost center* | Écart et explication |
| --- | --- | --- | --- |
| | | | |

## 5. Optimisations

| Piste | Gain chiffré | Ce qu'on perd | Retenue ? |
| --- | --- | --- | --- |
| | | | |

## 6. Alerte et teardown

- Alerte de budget (posée par l'enseignant) : *seuil relevé, ce qui se passe quand il est dépassé*
- Procédure de destruction : *commandes exactes, dans l'ordre*
- Vérification qu'il ne reste rien de facturé : *commandes et sortie attendue*
