# TODO (étape C4) : var.instance_count instances web.
#   - image var.image_name, gabarit var.flavor_name, groupe de sécurité de l'étape C3 ;
#   - user_data = templatefile("${path.module}/cloud-init.yaml.tftpl", { prefix = var.prefix }) ;
#   - une seule interface, sur le réseau privé (ovh_cloud_network_private_vrack.net.id) ;
#   - PAS d'IP publique ;
#   - pensez à l'ordre de création : l'instance doit pouvoir sortir sur Internet au démarrage.
#   - n'appliquez qu'après l'étape C5 : cloud-init doit trouver le volume au premier démarrage.
# Ressource utile : openstack_compute_instance_v2
#
# TODO (étape C5) : un volume de var.volume_size Go par instance, attaché à celle-ci.
# Ressources utiles : openstack_blockstorage_volume_v3, openstack_compute_volume_attach_v2
