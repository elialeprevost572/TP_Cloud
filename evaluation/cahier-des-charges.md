# Cahier des charges du projet

Chaque groupe choisit son projet (entreprise, ancien projet, projet personnel ou création de zéro). Il doit remplir les 15 exigences ci-dessous. Le sujet est choisi pendant la J1 et validé par l'enseignant sur la base de ces exigences ([fiche sujet](fiche-sujet.md)).

## Exigences

| Réf. | Domaine | Exigence | Preuve attendue |
| --- | --- | --- | --- |
| CDC-01 | Architecture | Au moins 3 services déployables indépendamment, découpage justifié | ADR + schéma C4 (niveaux 1 et 2) |
| CDC-02 | Architecture | Au moins un échange asynchrone via une file de messages | Message produit puis traité, visible dans les logs ou un test d'intégration |
| CDC-03 | Cloud native | Configuration par variables d'environnement, logs sur la sortie standard, aucun secret dans le dépôt | Revue du dépôt, scan de secrets |
| CDC-04 | Cloud native | Sondes de santé (liveness et readiness) sur chaque service | Sondes déclarées dans les manifests |
| CDC-05 | IaaS / IaC | Toute l'infrastructure OVHcloud créée par Terraform (réseau, cluster, registry, stockage), recréable depuis zéro, état distant | `terraform apply` puis `destroy` documentés dans le README et rejouables par l'enseignant |
| CDC-06 | IaaS / IaC | Au moins un service managé OVHcloud utilisé (base, stockage objet ou registry), choix justifié face à l'auto-hébergement | Paragraphe dans l'ADR |
| CDC-07 | Déploiement | Déploiement sur MKS avec Helm (ou équivalent), images dans un registry privé | Charts + registry |
| CDC-08 | Déploiement | Requests et limits définis, un autoscaler horizontal, une exposition par Ingress ou load balancer | Manifests + test de charge |
| CDC-09 | Déploiement | Déploiement déclenché par Git (GitOps ou pipeline), aucun `kubectl apply` manuel | Historique Git + journal du déploiement |
| CDC-10 | CI/CD | Pipeline : build, tests, analyse qualité, scan d'image, publication, déploiement | Pipeline vert + rapports |
| CDC-11 | Exploitation | Métriques et logs centralisés, un tableau de bord, au moins une alerte | Tableau de bord et alerte versionnés dans le dépôt, avec une capture |
| CDC-12 | Exploitation | Une panne simulée (service ou broker arrêté) avec un comportement dégradé maîtrisé (retry, circuit breaker ou repli) | Scénario de panne décrit dans le runbook, rejouable par l'enseignant, avec traces (logs, tableau de bord) |
| CDC-13 | FinOps | Estimation du coût mensuel de l'infra et procédure de teardown | Tableau dans le README |
| CDC-14 | Documentation | README et runbook : démarrer, déployer, diagnostiquer, restaurer | Fichiers dans le dépôt |
| CDC-15 | IA outil | Journal d'usage IA complet | Fichier dans le dépôt |

## Composant IA

**Composant IA : valorisé, non obligatoire.** Un groupe qui intègre un modèle dans son application obtient des points bonus s'il traite l'appel comme n'importe quelle dépendance externe : timeout, retry, repli, limitation de débit, métriques de tokens, de latence et de coût, et au moins un test de non-régression de prompt dans la CI.

## Documents liés

- [Checklist de rendu final](checklist-rendu-final.md)
- [Dossier d'hébergement](dossier-hebergement.md) : documents à tenir dans `docs/`
- [Journal d'usage IA](journal-ia.md) : modèle pour CDC-15
