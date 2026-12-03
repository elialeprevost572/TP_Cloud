variable "ovh_project_id" {
  description = "Identifiant du projet Public Cloud OVHcloud (service_name), visible dans l'espace client."
  type        = string
}

variable "prefix" {
  description = "Préfixe des ressources, propre au groupe (ex. grp3). Minuscules, chiffres et tirets."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9-]{3,20}$", var.prefix))
    error_message = "Le préfixe doit faire 3 à 20 caractères parmi [a-z0-9-]."
  }
}

variable "region" {
  description = "Région OpenStack du projet (ex. GRA11, SBG5)."
  type        = string
  default     = "GRA11"
}

variable "s3_region" {
  description = "Région du stockage objet S3 (ex. GRA, SBG)."
  type        = string
  default     = "GRA"
}

variable "vlan_id" {
  description = "VLAN du réseau privé dans le vRack (0 à 4096). null : attribué par l'API. Doit être unique par groupe si plusieurs groupes partagent un projet."
  type        = number
  default     = null
}

variable "subnet_cidr" {
  description = "Plage IP du sous-réseau privé."
  type        = string
  default     = "10.0.1.0/24"
}

variable "instance_count" {
  description = "Nombre d'instances web derrière le load balancer."
  type        = number
  default     = 2
}

variable "flavor_name" {
  description = "Gabarit d'instance (le plus petit suffit pour le TP)."
  type        = string
  default     = "d2-2"
}

variable "image_name" {
  description = "Image système des instances."
  type        = string
  default     = "Debian 12"
}

variable "volume_size" {
  description = "Taille du volume de données attaché à chaque instance (Go)."
  type        = number
  default     = 10
}
