# TODO (étape C3) : groupe de sécurité des instances web.
# Exigences :
#   - aucune règle par défaut (on part de zéro) ;
#   - entrée : TCP 80 uniquement depuis le sous-réseau privé (var.subnet_cidr) ;
#   - sortie : autorisée (installation des paquets via la gateway).
# Ressources utiles : openstack_networking_secgroup_v2, openstack_networking_secgroup_rule_v2
