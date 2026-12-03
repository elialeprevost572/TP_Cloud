# Estimation des coûts

> Aucun prix de mémoire : source et date obligatoires. Les prix et les durées restent à relever ; les cases vides ne sont pas remplies volontairement.

**Prix relevés le :** ____  **Source (URL) :** ____  **Devise, HT ou TTC :** ____  **Base :** 730 h par mois

## 1. Hypothèses

*Région, durée d'utilisation, trafic sortant, volume de données, nombre de nœuds (minimum et maximum de l'autoscaling), jetons du modèle IA s'il y en a un.*

- Région : à compléter (celle de l'enseignant, `OS_REGION_NAME` dans `openrc.sh`)
- Infra de la J1 : 2 instances, 2 volumes de 10 Go, 1 gateway, 1 load balancer « small », 1 IP flottante, 1 bucket applicatif, 1 bucket d'état
- Pas de modèle IA à ce stade

## 2. Détail

| Ressource (nom Terraform) | Quantité | Prix unitaire horaire | Par mois, allumé en continu | Pendant le module (heures réelles) |
| --- | --- | --- | --- | --- |
| Instance web (`openstack_compute_instance_v2.web`, flavor à confirmer) | 2 | | | |
| Stockage local de l'instance (facturé à part depuis le 1er octobre 2026) | 2 | | | |
| Volume de données 10 Go (`openstack_blockstorage_volume_v3.data`, nom à confirmer) | 2 | | | |
| Gateway (réseau privé, SNAT) | 1 | | | |
| IP flottante du load balancer | 1 | | | |
| Load balancer Octavia « small » | 1 | | | |
| Bucket applicatif (stockage objet) | 1 | | | |
| Bucket d'état Terraform (stockage objet, versionné) | 1 | | | |
| **Total** | | | | |

Les noms Terraform sont à corriger avec `terraform state list` et `terraform -chdir=bootstrap state list` quand le starter sera là : chaque ressource facturée doit avoir sa ligne.

**Changement de tarification à connaître :** d'après OVHcloud, depuis le 1er octobre 2026 le stockage local et l'IPv4 publique des instances sont deux lignes facturables distinctes, et les prix des instances ont évolué ([annonce du modèle à la carte](https://blog.ovhcloud.com/en/posts/public-cloud-pricing-model-update-2026/), [détail des nouveaux prix](https://blog.ovhcloud.com/en/posts/public-cloud-pricing-update-october-2026/), page lue via une recherche web le 03/12/2026, contenu non ouvert en entier). Les instances de ce TP n'ont pas d'IP publique, donc seul le stockage local est à compter.

Trafic : les pages de prix précisent que le trafic sortant d'une instance et les appels API du stockage objet ne sont pas facturés ([page des prix](https://us.ovhcloud.com/public-cloud/prices/)). À reconfirmer sur la page FR avant de l'écrire en dur.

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

- Alerte de budget (posée par l'enseignant) : **seuil de 3 €**, relevé dans le Centre de coûts (*Estimation de ma prochaine facture* > *Alerte de consommation à la demande*). C'est un avertissement : rien n'est coupé quand le seuil est dépassé.
- Procédure de destruction : *commandes exactes, dans l'ordre (voir étape C9 de l'énoncé)*
- Vérification qu'il ne reste rien de facturé : `openstack server list; openstack volume list; openstack loadbalancer list; openstack floating ip list`, les quatre listes doivent être vides.
