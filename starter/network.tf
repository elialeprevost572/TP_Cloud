# Réseau privé (Neutron, dans le vRack) + sous-réseau + gateway (routeur OpenStack avec SNAT).
# Ressources « ovh_cloud_* » (API v2) : les anciennes « ovh_cloud_project_network_private* »
# et « ovh_cloud_project_gateway » sont dépréciées depuis le provider ovh 2.2x (constaté le 28/11/2026).
resource "ovh_cloud_network_private_vrack" "net" {
  service_name = var.ovh_project_id
  name         = "${var.prefix}-net"
  region       = var.region
  vlan_id      = var.vlan_id
}

resource "ovh_cloud_network_private_vrack_subnet" "subnet" {
  service_name = var.ovh_project_id
  network_id   = ovh_cloud_network_private_vrack.net.id
  region       = var.region
  name         = "${var.prefix}-subnet"
  cidr         = var.subnet_cidr
  gateway_ip   = cidrhost(var.subnet_cidr, 1) # exigée par la gateway : sans elle, le routeur refuse le sous-réseau
  dhcp_enabled = true
}

resource "ovh_cloud_gateway" "gw" {
  service_name = var.ovh_project_id
  name         = "${var.prefix}-gw"
  region       = var.region
  subnet_ids   = [ovh_cloud_network_private_vrack_subnet.subnet.id]

  external_gateway = {
    enabled = true
    model   = "S"
  }
}
