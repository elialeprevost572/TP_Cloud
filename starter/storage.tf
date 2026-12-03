# TODO (étape C6 bis) : stockage objet S3.
#   - un bucket « ${var.prefix}-assets-<suffixe unique> » en région var.s3_region ;
#   - un utilisateur dédié (rôle objectstore_operator) + ses clés S3 ;
#   - une politique S3 qui limite cet utilisateur à CE bucket (moindre privilège).
# Ressources utiles : ovh_cloud_storage_object_bucket, ovh_cloud_project_user,
#                     ovh_cloud_project_user_s3_credential, ovh_cloud_project_user_s3_policy
