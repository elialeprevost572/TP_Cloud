terraform {
  required_version = ">= 1.6"

  required_providers {
    ovh = {
      source  = "ovh/ovh"
      version = "~> 2.26"
    }
    openstack = {
      source  = "terraform-provider-openstack/openstack"
      version = "~> 3.4"
    }
  }

  # TODO (étape C7) : passer à un état distant S3 sur OVHcloud.
  # Indice : un bloc backend "s3" {} vide + un fichier backend.hcl (voir l'énoncé).
}
