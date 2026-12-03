# Dossier d'hébergement du projet

En entreprise, une infrastructure n'est pas livrée avec son seul code : on doit aussi pouvoir dire **pourquoi** elle est là, **ce qui** tourne et **où**, **combien** elle coûte et **comment** on repart après un sinistre. Vous tenez ce dossier dans `docs/`, et vous le **complétez** d'une journée à l'autre, sans le réécrire.

## Les documents

| Document | Question à laquelle il répond | Modèle | Dans votre dépôt | Exigences |
| --- | --- | --- | --- | --- |
| ADR hébergeur | Pourquoi OVHcloud, même si c'est imposé ? | `dossier/adr-hebergeur.md` | `docs/adr/0000-hebergeur.md` | CDC-06 |
| Récapitulatif de l'hébergement | Quel service tourne où, géré par qui, avec quelles données ? | `dossier/hebergement.md` | `docs/hebergement.md` | CDC-05, CDC-06 |
| Estimation des coûts | Combien par mois, et si on oublie de détruire ? | `dossier/couts.md` | `docs/couts.md` | CDC-13 |
| ADR de découpage | Pourquoi ces services ? | fourni en J2 | `docs/adr/0001-….md` | CDC-01, CDC-06 |
| ADR managé ou auto-hébergé | Pourquoi cette base, ce broker, ce registry ? | même modèle qu'en J2 | `docs/adr/` | CDC-06 |
| PRA | Que perd-on, et comment repart-on après un sinistre ? | `dossier/pra.md` | `docs/pra.md` | CDC-12, CDC-14 |
| Runbook | Comment démarrer, déployer, diagnostiquer, restaurer ? | `dossier/runbook.md` | `docs/runbook.md` | CDC-12, CDC-14 |

Le `README` de votre dépôt contient un lien vers chacun de ces documents. Le tableau des coûts peut rester dans `docs/couts.md`, à condition que le `README` y renvoie.

## Les étapes

| Journée | À écrire | À mettre à jour |
| --- | --- | --- |
| J1 | ADR 0000 hébergeur, récapitulatif (infra de la J1), coûts (infra de la J1) | |
| J2 | ADR 0001 découpage | Récapitulatif : les services, leurs bases, le broker (« prévu ») |
| J3 | ADR managé ou auto-hébergé ; PRA : objectifs, sauvegardes, scénarios | Récapitulatif et coûts : cluster, registry, load balancer, volumes |
| J4 | Runbook ; PRA : **une restauration testée** | Tout : le dossier décrit ce qui est réellement déployé |

## Règles

- **Une décision imposée se documente aussi** : on écrit qui l'impose, ce qu'on aurait comparé, et ce qu'elle entraîne.
- **Aucun secret** : ni mot de passe, ni clé, ni contenu d'état Terraform. On note **où** se trouve un secret, jamais sa valeur.
- **Chaque prix et chaque engagement de service porte sa source et sa date de consultation.**
- **Un document non vérifié ne compte pas** : le récapitulatif se compare à `terraform state list`, les coûts au *Cost center*, le PRA se rejoue.
- Un texte produit par une IA se relit et se vérifie comme du code, puis se consigne dans `docs/journal-ia.md`.
