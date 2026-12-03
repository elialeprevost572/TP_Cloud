# TODO (étape C6) : load balancer HTTP public devant les instances.
#   1. Load balancer Octavia de gabarit « small » dans le sous-réseau privé
#      (data "openstack_lb_flavor_v2" + openstack_lb_loadbalancer_v2)
#      Indice : l'adresse d'entrée (VIP) se place avec vip_subnet_id ; la gateway doit exister avant.
#   2. Listener HTTP:80 → pool ROUND_ROBIN → un membre par instance → moniteur HTTP sur /
#      (openstack_lb_listener_v2, _pool_v2, _member_v2, _monitor_v2)
#      Indice : un membre par instance avec le même count que compute.tf ; son adresse est
#      l'IP privée de l'instance (attribut access_ip_v4) et il faut préciser son subnet_id.
#   3. IP flottante sur le réseau externe « Ext-Net », associée au port VIP du LB
#      (openstack_networking_floatingip_v2, openstack_networking_floatingip_associate_v2)
#      Indice : le port VIP est l'attribut vip_port_id du load balancer.
