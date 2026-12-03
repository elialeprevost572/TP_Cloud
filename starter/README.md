# Starter : TP J1 · Terraform sur OVHcloud

Suivez la partie C de l'énoncé du TP. Fichiers fournis :

| Fichier | État |
| --- | --- |
| `versions.tf`, `providers.tf`, `variables.tf` | fournis (état local au départ) |
| `network.tf` | fourni : réseau privé, sous-réseau, gateway (à lire et comprendre) |
| `bootstrap/` | presque complet : bucket de l'état distant, un TODO dans `main.tf` (étape C7) |
| `cloud-init.yaml.tftpl` | fourni : installe nginx, monte le volume, génère la page |
| `security.tf`, `compute.tf`, `loadbalancer.tf`, `storage.tf`, `outputs.tf` | **à compléter** (TODO) |
| `terraform.tfvars.example`, `bootstrap/terraform.tfvars.example` | à copier sans le suffixe `.example` (copies ignorées par Git) |
| `backend.hcl.example` | à copier en `backend.hcl` et à compléter (étape C7) |
| `openrc.sh.example` | **à ne pas copier** : modèle des variables `OVH_*` à ajouter à votre `../openrc.sh` |
