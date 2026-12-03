output "network_id" {
  description = "Identifiant du réseau privé (à retrouver avec `openstack network list`)."
  value       = ovh_cloud_network_private_vrack.net.id
}

# TODO : ajouter app_url (http://<IP flottante>/), instances_private_ips, s3_bucket,
#        s3_endpoint, s3_access_key_id et s3_secret_access_key (sensible !).
