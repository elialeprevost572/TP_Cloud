# Bootstrap : crée le bucket de l'état Terraform distant et des clés S3 dédiées.
# À lancer UNE fois par groupe, avec un état local (conservé hors Git, à ne pas perdre).
terraform {
  required_version = ">= 1.6"
  required_providers {
    ovh = {
      source  = "ovh/ovh"
      version = "~> 2.26"
    }
  }
}

provider "ovh" {}

variable "ovh_project_id" {
  description = "Identifiant du projet Public Cloud."
  type        = string
}

variable "prefix" {
  description = "Préfixe du groupe."
  type        = string
}

variable "s3_region" {
  description = "Région S3 (ex. GRA)."
  type        = string
  default     = "GRA"
}

resource "ovh_cloud_storage_object_bucket" "tfstate" {
  service_name = var.ovh_project_id
  region       = var.s3_region
  name         = "${var.prefix}-tfstate-${substr(var.ovh_project_id, 0, 8)}"
  versioning   = { status = "ENABLED" } # garde l'historique des états
}

resource "ovh_cloud_project_user" "tfstate" {
  service_name = var.ovh_project_id
  description  = "${var.prefix} : accès à l'état Terraform"
  role_name    = "objectstore_operator"
}

resource "ovh_cloud_project_user_s3_credential" "tfstate" {
  service_name = var.ovh_project_id
  user_id      = ovh_cloud_project_user.tfstate.id
}

# TODO (étape C7, avant l'apply) : limiter cet utilisateur au SEUL bucket de l'état,
# comme à l'étape C6 bis (ovh_cloud_project_user_s3_policy).
# En plus des actions de C6 bis, autorisez les actions sur les VERSIONS (bucket versionné) :
# s3:ListBucketVersions, s3:GetObjectVersion, s3:DeleteObjectVersion.

output "bucket" {
  value = ovh_cloud_storage_object_bucket.tfstate.name
}

output "aws_access_key_id" {
  value = ovh_cloud_project_user_s3_credential.tfstate.access_key_id
}

output "aws_secret_access_key" {
  value     = ovh_cloud_project_user_s3_credential.tfstate.secret_access_key
  sensitive = true
}
