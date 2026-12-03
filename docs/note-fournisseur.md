# Note fournisseur (OVHcloud)

> Version de travail : une ligne par question pour l'instant. La page finale (ressources créées et ce que fait le fournisseur derrière : hyperviseur, réseau, stockage) sera rédigée à partir de `docs/notes-cli.md`.

## Étape C1 : réseau fourni (`infra/network.tf`)

- **Quel composant OpenStack porte le réseau privé ? Et la gateway ?**
  Le réseau privé est un réseau Neutron (ressource `ovh_cloud_network_private_vrack`), transporté dans le vRack avec un VLAN, plus son sous-réseau `10.0.1.0/24` avec DHCP. La gateway (`ovh_cloud_gateway`) apparaît côté OpenStack comme un routeur Neutron, avec une passerelle externe vers `Ext-Net` et du SNAT.
- **Pourquoi une gateway est-elle nécessaire si les instances n'ont pas d'IP publique ?**
  Sans IP publique, une instance ne peut pas joindre Internet. Au premier démarrage, cloud-init doit télécharger nginx. La gateway traduit les adresses privées vers une adresse publique (SNAT) pour les connexions sortantes. Elle ne permet pas de connexion entrante.
