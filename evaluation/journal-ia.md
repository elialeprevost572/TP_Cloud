# Journal d'usage IA (à tenir dans votre dépôt : `docs/journal-ia.md`)

Règle : rien n'est livré sans avoir été compris **et** validé par un outil ou un test. Un journal sans aucune correction est suspect.

| Date | Outil | Tâche | Ce qui a été généré | Ce qui a été corrigé ou rejeté | Validation |
| --- | --- | --- | --- | --- | --- |
| 2026-12-01 | *(exemple)* assistant de code | Terraform du réseau privé | `network.tf` (réseau, sous-réseau, gateway) | CIDR en conflit avec l'existant ; région codée en dur remplacée par une variable | `terraform validate`, `tflint`, `terraform plan` |
| | | | | | |
