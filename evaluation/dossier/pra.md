# Plan de reprise d'activité (PRA)

> À copier dans `docs/pra.md`. Objectifs et sauvegardes en J3, **test réel** en J4. Vous connaissez déjà le PRA et le PCA : ici, vous l'appliquez à **votre** infrastructure OVHcloud.

## 1. Objectifs

**RPO** : quantité de données que l'on accepte de perdre. **RTO** : temps maximal pour revenir en service. Un objectif se justifie par le besoin métier.

| Composant ou parcours | Criticité | RPO visé | RTO visé | Justification métier | Mesuré au test |
| --- | --- | --- | --- | --- | --- |
| | | | | | |

## 2. Ce qui est sauvegardé, et ce qui se reconstruit

| Élément | Sauvegardé ou reconstruit ? | Comment (outil, commande) | Fréquence | Où (autre région ?) | Conservation |
| --- | --- | --- | --- | --- | --- |
| Base(s) de données | | | | | |
| Messages en attente dans le broker | | | | | |
| État Terraform | | | | | |
| Infrastructure | | `terraform apply` | | Git | |
| Images | | | | | |
| Configuration du cluster | | | | | |
| Secrets | | | | | |

⚠️ Une sauvegarde stockée au même endroit que l'original disparaît avec lui. Un volume répliqué n'est pas une sauvegarde : il réplique aussi une suppression.

## 3. Scénarios

| Sinistre | Ce que l'utilisateur voit | Ce qui est perdu | Reprise | RTO tenu ? |
| --- | --- | --- | --- | --- |
| Suppression accidentelle de données | | | | |
| Perte d'un nœud | | | | |
| Perte de la zone | | | | |
| Perte de la région | | | | |
| Perte ou corruption de l'état Terraform | | | | |
| Fuite d'une clé d'accès | | | | |

Si un scénario n'est **pas** couvert, écrivez-le, avec la raison (coût, besoin) et ce qu'il faudrait pour le couvrir.

## 4. Procédure de reprise

Déclenchement : *qui décide, sur quel signal ?*

| Ordre | Action | Commande exacte | Vérification |
| --- | --- | --- | --- |
| 1 | | | |

## 5. Test de restauration

Sur **vos** ressources et avec des données **synthétiques** uniquement : sauvegarder, détruire, restaurer, vérifier.

| Date | Scénario joué | Données avant / après | RPO mesuré | RTO mesuré | Preuve (journal, capture) | À corriger |
| --- | --- | --- | --- | --- | --- | --- |
| | | | | | | |

✅ **Critère de réussite :** un enregistrement créé avant la sauvegarde est présent après la restauration, et quelqu'un d'autre que l'auteur a suivi la procédure.
