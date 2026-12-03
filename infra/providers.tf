# Deux API, deux providers :
# - ovh       : API OVHcloud (projet, réseau privé, gateway, stockage S3, utilisateurs).
#               Identifiants : OVH_ENDPOINT, OVH_CLIENT_ID, OVH_CLIENT_SECRET (compte de service).
# - openstack : API OpenStack du projet (Nova, Neutron, Cinder, Octavia).
#               Identifiants : variables OS_* chargées par `source openrc.sh`.
# Aucun identifiant n'est écrit ici : tout passe par l'environnement.
provider "ovh" {}

provider "openstack" {
  region = var.region
}
