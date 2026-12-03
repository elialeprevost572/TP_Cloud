# TP J1 : IaaS sur OVHcloud, de la CLI à Terraform

**Journée :** J1, après le cours « IaaS sur OVHcloud » · **En groupe** (celui du projet) · **Rendus :** fiche sujet validée sur place ; **rendu 1** avant la J2

> **Rappel du cours :** OVHcloud Public Cloud est un OpenStack, piloté par deux API : OpenStack (Keystone, Nova, Neutron, Cinder, Octavia) et l'API OVHcloud (vRack, gateway, S3). La CLI et Terraform appellent ces mêmes API. L'état Terraform contient des secrets : il est stocké à distance et jamais versionné. Tout code généré par une IA passe `validate`, `tflint` et un scan avant d'être conservé. Tout ce qui existe se paie : alerte de budget au début, destruction à la fin.

## Objectifs

À la fin du TP, votre groupe a :
- **Partie A** : un accès OpenStack opérationnel (`openstack token issue` fonctionne avec **votre** `openrc.sh`), et créé **à la main** un réseau privé, une VM et un volume, en observant les appels d'API, puis tout détruit.
- **Partie B** : une **fiche sujet**.
- **Partie C** : une infrastructure OVHcloud **entièrement décrite en Terraform** (réseau privé, gateway, 2 instances, volumes, load balancer, bucket S3, état distant), recréée depuis zéro, puis **détruite**.

Architecture visée en partie C :

```
Internet ──► IP flottante ──► Load balancer (Octavia, « small »)
                                    │  HTTP:80, round robin
                 ┌──────────────────┴─────────────────┐
   Réseau privé 10.0.1.0/24 (vRack)                   │
     web-0 (nginx) + volume 10 Go      web-1 (nginx) + volume 10 Go
                 └── sortie Internet via la Gateway (SNAT) ──┘
   Bucket S3 « <prefix>-assets-… »  +  utilisateur limité à ce bucket
```

Dans toutes les commandes, remplacez `<prefix>` par le nom court de votre groupe (par exemple `grp3`, 3 à 20 caractères parmi `a-z`, `0-9` et `-`) : chaque ressource doit dire **à qui** elle appartient.

## Prérequis

| Outil | Version minimale | Vérification |
| --- | --- | --- |
| CLI OpenStack + extension Octavia | récente | `openstack --version` et `openstack loadbalancer --help` (`pipx install python-openstackclient && pipx inject python-openstackclient python-octaviaclient`) |
| Client SSH et une clé | | `ls ~/.ssh/id_ed25519.pub` (sinon : `ssh-keygen -t ed25519`) |
| Git | | `git --version` |
| Terraform | 1.6 | `terraform -version` |
| TFLint | 0.50 | `tflint --version` |
| CLI AWS (pour S3) | v2 | `aws --version` |
| Checkov **ou** Trivy | récente | `checkov --version` / `trivy --version` |

Accès : un projet Public Cloud OVHcloud par groupe (ou un utilisateur par groupe), et des clés d'API OVHcloud pour la partie C, fournis par l'enseignant.

---

## Partie A : OpenStack à la main

### Étape A1 : console OVHcloud, utilisateur OpenStack, dépôt du groupe

1. Dans l'espace client OVHcloud, ouvrez le projet Public Cloud de votre groupe.
2. **Avant** de créer quoi que ce soit, vérifiez que l'**alerte de consommation** posée par l'enseignant est active : **Centre de coûts** > onglet *Estimation de ma prochaine facture* > *Alerte de consommation à la demande*. Relevez son seuil (il servira dans `docs/couts.md`). C'est un avertissement, pas un plafond : rien n'est coupé quand le seuil est dépassé.
3. Créez un **utilisateur OpenStack** dédié au TP, avec les rôles nécessaires au calcul, au réseau et aux volumes, et pas plus.
4. Téléchargez son fichier **OpenStack RC** (`openrc.sh`) pour la région indiquée par l'enseignant.

   > **À quoi sert `openrc.sh` ?** Son nom vient d'*OpenStack* et du suffixe Unix `rc` (comme dans `.bashrc`). C'est un script qui définit les variables d'environnement `OS_*` : URL d'authentification, projet, utilisateur, région. La CLI `openstack` et, en partie C, le provider Terraform `openstack` les utilisent pour s'authentifier. Chargez-le avec `source openrc.sh` (et non `./openrc.sh`) dans **chaque nouveau terminal**. Il donne accès à votre projet : ne le committez jamais.

5. Créez le dépôt Git du groupe et protégez-le **avant** le premier commit :

```bash
# Créer le dépôt Git du groupe
mkdir projet && cd projet && git init
# Exclure de Git tout ce qui contient des secrets ou un état : identifiants OpenStack,
# valeurs des variables, état Terraform, cache des providers, configuration du backend
printf 'openrc*\n!openrc*.example\n*.tfvars\n!*.tfvars.example\n*.tfstate*\n.terraform/\nbackend.hcl\n' > .gitignore
# Ranger le fichier d'identifiants téléchargé dans l'espace client
mv ~/Téléchargements/openrc.sh .      # adaptez le chemin
# Contrôle : Git doit ignorer ce fichier
git status                             # openrc.sh ne doit PAS apparaître
```

✅ **Critère de réussite :** vous avez relevé le seuil de l'alerte de consommation, et `git status` ne montre pas `openrc.sh`.

### Étape A2 : s'authentifier et explorer le catalogue

```bash
# Charger les variables OS_* (utilisateur, projet, région) dans ce terminal
source openrc.sh                       # le mot de passe de l'utilisateur est demandé
# S'authentifier auprès de Keystone : affiche la date d'expiration du jeton obtenu
openstack token issue -f value -c expires
openstack catalog list                 # les services et leurs URL dans la région
openstack flavor list                  # les « tranches » de serveur proposées
openstack image list | grep -i debian    # les images Debian disponibles
openstack network list                 # Ext-Net : le réseau public du fournisseur
```

✅ **Critère de réussite :** `token issue` affiche une date d'expiration. Vous savez retrouver dans `catalog list` l'URL de Nova (`compute`), de Neutron (`network`) et de Cinder (`volumev3` ou `block-storage`, selon la version).

### Étape A3 : réseau privé, VM et volume

```bash
# Réseau privé (Neutron) et son sous-réseau, sans routeur
openstack network create <prefix>-net
openstack subnet create <prefix>-subnet --network <prefix>-net \
  --subnet-range 10.0.0.0/24 --gateway none

# Clé SSH : la clé publique est copiée dans la VM au démarrage
openstack keypair create --public-key ~/.ssh/id_ed25519.pub <prefix>-key
# VM (Nova), branchée sur le réseau public (Ext-Net) et sur le réseau privé
openstack server create <prefix>-vm \
  --flavor <le plus petit flavor de la liste> --image "<image Debian de la liste>" \
  --network Ext-Net --network <prefix>-net --key-name <prefix>-key
# Suivre la création : BUILD, puis ACTIVE avec une adresse publique et une privée
openstack server show <prefix>-vm -c status -c addresses   # répéter jusqu'à ACTIVE

# Volume (Cinder) de 10 Go : un disque indépendant de la VM
openstack volume create <prefix>-vol --size 10
# Le brancher sur la VM, comme un disque supplémentaire
openstack server add volume <prefix>-vm <prefix>-vol
# Vérifier que le volume est attaché (statut in-use)
openstack volume list
```

Connectez-vous à la VM (`ssh debian@<IP publique>`), puis lancez `lsblk` et `ip addr`.

Répondez en une ligne chacune, dans `docs/notes-cli.md` (elles serviront à la note fournisseur du rendu 1) :
- Juste après `server create`, quel est le statut de la VM ? Pourquoi la commande rend-elle la main avant que la VM ne tourne ?
- Où apparaît le volume dans `lsblk` ? Qu'est-ce que ce disque, physiquement ?
- Quel groupe de sécurité est appliqué à la VM (`openstack server show <prefix>-vm -c security_groups`) ? Que laisse-t-il passer (`openstack security group rule list default`) ?

✅ **Critère de réussite :** la VM est `ACTIVE` avec une adresse sur `Ext-Net` et une sur `10.0.0.0/24`, le volume est `in-use`, et `lsblk` montre un disque de 10 Go.

### Étape A4 : observer l'API derrière la CLI

```bash
# --debug affiche le détail des échanges avec l'API ; on ne garde que les requêtes
# HTTP envoyées (lignes « REQ: curl »), coupées à 160 caractères pour rester lisibles
openstack --debug server list 2>&1 | grep -E "^REQ: curl" | cut -c1-160
openstack --debug volume list 2>&1 | grep -E "^REQ: curl" | cut -c1-160
```

Complétez dans `docs/notes-cli.md` :

| Commande | Service appelé en premier | Service qui répond à la demande | Méthode HTTP et chemin |
| --- | --- | --- | --- |
| `server list` | | | |
| `volume list` | | | |

✅ **Critère de réussite :** vous retrouvez l'appel à Keystone (jeton), puis l'appel au service concerné (Nova ou Cinder), avec son URL.

### Étape A5 : tout détruire (obligatoire)

```bash
# Supprimer dans l'ordre inverse de la création : un volume attaché ne peut pas être supprimé
openstack server remove volume <prefix>-vm <prefix>-vol
openstack volume delete <prefix>-vol
# --wait : rendre la main seulement quand la VM a disparu (le réseau est alors libéré)
openstack server delete --wait <prefix>-vm
openstack subnet delete <prefix>-subnet
openstack network delete <prefix>-net
openstack keypair delete <prefix>-key

# Contrôle : plus rien à votre préfixe, et aucune IP publique réservée (elle serait facturée)
openstack server list; openstack volume list
openstack network list | grep <prefix>; openstack floating ip list
```

✅ **Critère de réussite :** aucune ressource à votre préfixe ne subsiste. Un volume oublié continue d'être facturé, même sans VM.

---

## Partie B : fiche sujet

1. Copiez le modèle `evaluation/fiche-sujet.md` dans votre dépôt, sous `docs/fiche-sujet.md`.
2. Remplissez-le en groupe, en **une page** : contexte, acteurs, parcours principal, au moins **3 services** provisoires et les données de chacun, au moins **un échange asynchrone** (producteur → événement → consommateur), données, composant IA éventuel, stack envisagée.
3. Faites-la valider par l'enseignant. Vous pouvez avancer sur la partie C en attendant son passage.

C'est une **première version**, pas encore une conception : en J2, vous la confronterez au cours et la défendrez dans un ADR. Gardez cette version telle quelle : l'écart avec votre ADR fait partie du recul attendu.

✅ **Critère de réussite :** fiche « validée » ou « validée avec réserves » avant la fin de la journée. Une fiche « à revoir » doit être corrigée et validée avant la J2.

---

## Partie C : l'infrastructure en Terraform

Les commandes de cette partie se lancent dans le dossier `infra/` de votre dépôt ; les fichiers `docs/` restent à la racine du dépôt.

### Mise en place

Le **starter** est le squelette Terraform de cette partie, remis par l'enseignant. Une partie des fichiers est fournie complète, l'autre contient des `TODO` à compléter à partir de l'étape C3 : la liste est dans son `README.md`. Copiez-le dans le dossier `infra/` de votre dépôt.

1. Copiez le starter :

   ```bash
   cd projet
   mkdir infra && cp -r <chemin du starter>/. infra/ && cd infra
   cp terraform.tfvars.example terraform.tfvars
   ```

2. Complétez **votre** fichier `../openrc.sh`. Terraform utilise deux API, donc deux jeux d'identifiants :

   | Provider Terraform | Variables | Origine |
   | --- | --- | --- |
   | `openstack` | `OS_*` | déjà dans votre `openrc.sh` (partie A) |
   | `ovh` | `OVH_*` | à **ajouter** à la fin de `../openrc.sh` : lignes `export OVH_…` de `openrc.sh.example`, avec les valeurs fournies par l'enseignant |

   ⚠️ N'écrivez **jamais** de vraie clé dans `openrc.sh.example` : ce fichier est suivi par Git, et Terraform ne le lit pas.

3. Chargez le fichier avec `source` (pas `./openrc.sh`), puis vérifiez les deux jeux d'identifiants. À refaire dans chaque nouveau terminal :

   ```bash
   source ../openrc.sh
   openstack token issue -f value -c expires  # identifiants OpenStack
   env | grep -o '^OVH_[A-Z_]*'               # noms des variables OVH_*, sans les valeurs
   ```

4. Initialisez Terraform :

   ```bash
   terraform init
   ```

✅ **Critère de réussite :** toutes les variables `OVH_*` du modèle sont listées, `terraform init` affiche *Terraform has been successfully initialized* et `git status` ne montre **ni** `openrc.sh` **ni** `terraform.tfvars`. Le `.gitignore` fourni dans `infra/` s'en charge aussi : ne le supprimez pas.

### Étape C1 : lire le réseau fourni

**Pourquoi :** Comprendre avant d'appliquer : sans IP publique, les instances ont quand même besoin de la gateway pour sortir sur Internet (installer nginx).

Lisez `network.tf`, puis répondez dans `docs/note-fournisseur.md` (une ligne par question pour l'instant) :
- Quel composant OpenStack porte le réseau privé ? Et la gateway ?
- Pourquoi une gateway est-elle nécessaire si les instances n'ont pas d'IP publique ?

### Étape C2 : premier `plan` et premier `apply`

**Pourquoi :** Prendre en main le cycle Terraform (vérifier, planifier, appliquer) et constater que Terraform et la CLI pilotent les mêmes API.

```bash
# Vérifier sans rien créer : mise en forme, cohérence du code, bonnes pratiques
terraform fmt -check && terraform validate && tflint
# Calculer les changements et les enregistrer dans tfplan, pour appliquer exactement ce plan
terraform plan -out=tfplan
# Créer les ressources prévues par le plan
terraform apply tfplan
# Contrôler côté fournisseur, avec la CLI : Terraform a appelé les mêmes API
openstack network list && openstack subnet list && openstack router list
```

✅ **Critère de réussite :** votre réseau, votre sous-réseau et votre gateway apparaissent dans la CLI. La gateway apparaît comme un **routeur**. `tflint` signale encore des variables inutilisées : c'est normal à ce stade.

### Étape C3 : groupe de sécurité

**Pourquoi :** Moindre privilège réseau : une seule porte d'entrée, le port 80, et seulement depuis le sous-réseau, d'où vient le load balancer.

Complétez `security.tf` (voir les TODO).

✅ **Critère de réussite :** `openstack security group rule list <prefix>-web` montre **une seule** règle d'entrée (TCP 80 depuis 10.0.1.0/24) et une règle de sortie.

### Étape C4 : instances

**Pourquoi :** Décrire le calcul et vérifier par le `plan`, avant toute création, qu'aucune instance n'est exposée directement sur Internet.

Complétez `compute.tf` (instances), puis vérifiez sans appliquer :

```bash
# Vérifier le code et lire le plan : 2 instances à créer, aucune adresse publique
terraform fmt -check && terraform validate && terraform plan
```

⚠️ **N'appliquez pas encore.** Au premier démarrage, cloud-init attend le volume de données pour le formater et le monter. Des instances créées sans volume ne le monteront jamais, même si vous l'attachez ensuite. L'`apply` se fait à la fin de l'étape C5.

✅ **Critère de réussite :** le `plan` prévoit 2 instances, chacune avec une seule interface, sur le réseau privé.

### Étape C5 : volumes, puis `apply`

**Pourquoi :** Séparer le disque système, jetable, des données, qui survivent à l'instance ; vérifier que la configuration au démarrage (cloud-init) se fait sans intervention.

Complétez `compute.tf` (volumes et attachements), puis `plan` et `apply`. Attendez une à deux minutes avant de lire le journal de console.

```bash
# Les 2 instances : état ACTIVE, une seule adresse, en 10.0.1.x
openstack server list
# Fin du journal de démarrage de web-0 : cloud-init a-t-il terminé ?
openstack console log show <prefix>-web-0 | tail -20
# Les 2 volumes : in-use, chacun attaché à une instance
openstack volume list
```

✅ **Critères de réussite :**
- 2 instances `ACTIVE`, **sans** IP publique ;
- le journal de console montre la fin de cloud-init (`Cloud-init … finished`) ;
- `openstack volume list` affiche 2 volumes `in-use`, chacun attaché à une instance.

### Étape C6 : load balancer

**Pourquoi :** Exposer le service par **un seul** point d'entrée public, réparti sur deux instances avec un contrôle de santé ; les instances restent privées.

Complétez `loadbalancer.tf` et `outputs.tf` (`app_url`).

```bash
terraform apply
# Le load balancer met quelques minutes à être prêt
openstack loadbalancer list            # attendre provisioning_status = ACTIVE
# Les membres du pool : ONLINE si le contrôle de santé (HTTP sur /) répond
openstack loadbalancer member list <prefix>-web
# 4 requêtes sur l'URL publique : le titre de la page doit alterner entre web-0 et web-1
for i in 1 2 3 4; do curl -s "$(terraform output -raw app_url)" | grep h1; done
```

✅ **Critère de réussite :** les réponses alternent entre `web-0` et `web-1`, et la page indique *Volume de données : monté sur /data*.

### Étape C6 bis : stockage objet

**Pourquoi :** Stocker des fichiers hors des instances (l'équivalent de S3) avec un utilisateur dédié, limité à son seul bucket : une clé qui fuit n'expose qu'un usage.

Complétez `storage.tf` et les sorties S3 de `outputs.tf`, puis appliquez. Les `export` lisent des sorties qui n'existent qu'après l'`apply`.

```bash
# Créer le bucket, l'utilisateur applicatif, ses clés et sa politique
terraform fmt -check && terraform validate && terraform apply
# Utiliser les clés de l'utilisateur applicatif : la CLI aws lit ces deux variables
export AWS_ACCESS_KEY_ID=$(terraform output -raw s3_access_key_id)
export AWS_SECRET_ACCESS_KEY=$(terraform output -raw s3_secret_access_key)
# Adresse du service S3 d'OVHcloud et nom du bucket, gardés dans deux variables
EP=$(terraform output -raw s3_endpoint); B=$(terraform output -raw s3_bucket)
# Écrire un fichier dans le bucket, puis lister le bucket pour le relire
# (--endpoint-url : S3 d'OVHcloud et non d'AWS ; --region gra : région S3, pas GRA11)
echo "bonjour" > test.txt
aws --endpoint-url "$EP" --region gra s3 cp test.txt "s3://$B/test.txt"
aws --endpoint-url "$EP" --region gra s3 ls "s3://$B/"
# Lister tous les buckets du projet avec ces mêmes clés
aws --endpoint-url "$EP" --region gra s3 ls          # que voyez-vous ? pourquoi ?
```

✅ **Critère de réussite :** l'objet est écrit et relu. L'utilisateur applicatif **ne peut pas** accéder à un autre bucket.

### Étape C7 : état distant

**Pourquoi :** Jusqu'ici, l'état Terraform (le lien entre votre code et les ressources réelles) n'existe que sur un poste. Un autre membre du groupe ou la CI (J3) ne le voit pas, et leur `plan` voudrait **tout recréer en double** ; un poste perdu rend l'infra ingérable. L'état contient aussi des secrets : il ne peut pas aller dans Git. Le bucket d'état, versionné et accessible par des clés dédiées, fait de l'infra un bien du groupe, et plus d'un poste.

1. **Complétez le TODO de `bootstrap/main.tf` avant tout `apply`** : une politique qui limite l'utilisateur de l'état au seul bucket de l'état, comme à l'étape C6 bis. Sans elle, cet utilisateur n'a aucun droit sur le bucket et la migration échoue (`403 Forbidden`).
2. Appliquez **une seule fois** le dossier `bootstrap/`, avec un état local. Il crée le bucket d'état, avec versioning, et des clés dédiées. Ne détruisez pas ce dossier et ne perdez pas son état local. **Gardez ce bucket jusqu'à la fin du module** : il ne contient que quelques Ko d'état, et le stockage objet coûte environ 0,007 € HT par Go et par mois (catalogue OVHcloud, 28/11/2026), donc presque rien.

   ```bash
   # Créer le bucket d'état et son utilisateur, avec un état local propre à bootstrap/
   cd bootstrap && cp terraform.tfvars.example terraform.tfvars && terraform init && terraform apply && cd ..
   # Lister ce que le bootstrap gère, sans quitter le dossier courant (-chdir)
   terraform -chdir=bootstrap state list    # doit contenir ovh_cloud_project_user_s3_policy.tfstate
   ```

3. Ajoutez `backend "s3" {}` dans `versions.tf`, puis copiez `backend.hcl.example` en `backend.hcl` et mettez-y le nom du bucket (`terraform -chdir=bootstrap output -raw bucket`). Gardez `region = "gra"` : c'est la région de l'endpoint S3, pas la région OpenStack `GRA11`.
4. Migrez l'état avec les clés **du bootstrap**, lues dans ses sorties (pas celles de l'étape C6 bis) :

```bash
# Clés de l'utilisateur de l'état, lues dans les sorties du bootstrap :
# Terraform les utilise pour lire et écrire l'état dans le bucket
export AWS_ACCESS_KEY_ID=$(terraform -chdir=bootstrap output -raw aws_access_key_id)
export AWS_SECRET_ACCESS_KEY=$(terraform -chdir=bootstrap output -raw aws_secret_access_key)
# Configurer le backend S3 avec backend.hcl, puis copier l'état local dans le bucket
terraform init -backend-config=backend.hcl -migrate-state   # répondre « yes »
# Preuve que l'état a été transféré sans perte : Terraform retrouve toutes les ressources
terraform plan     # doit annoncer : No changes.
```

⚠️ Ce backend n'a **pas de verrou** : un seul membre du groupe lance `apply` à la fois.

✅ **Critère de réussite :** `No changes`, aucun fichier `terraform.tfstate` local à jour, et la politique de l'utilisateur de l'état apparaît dans `terraform -chdir=bootstrap state list`.

### Étape C8 : validation par outil

**Pourquoi :** « Ça marche » ne suffit pas : un scan révèle les défauts de sécurité, et chaque alerte est corrigée ou justifiée. C'est aussi la règle pour tout code produit par une IA.

```bash
# Mise en forme de tous les fichiers, y compris bootstrap/
terraform fmt -check -recursive
# Cohérence du code : syntaxe, références, types
terraform validate
# Bonnes pratiques et erreurs propres aux providers
tflint                     # 0 avertissement désormais
# Scan de sécurité de la configuration (ports ouverts, chiffrement, TLS…)
checkov -d . --quiet       # ou : trivy config .
```

Pour chaque alerte de sécurité, corrigez-la ou justifiez-la en une ligne dans le README. Copiez la sortie dans `docs/validation.txt`.

### Étape C8 bis : dossier d'hébergement

**Pourquoi :** Rendre l'infra compréhensible par quelqu'un d'autre : où est quoi, qui gère quoi, ce que cela coûte, et pourquoi cet hébergeur.

Copiez trois modèles de `evaluation/dossier/` dans votre dépôt, puis remplissez-les pour l'infra de la J1 (vue d'ensemble : `evaluation/dossier-hebergement.md`) :

| Modèle | Destination | Contenu |
| --- | --- | --- |
| `adr-hebergeur.md` | `docs/adr/0000-hebergeur.md` | Pourquoi OVHcloud, **même si c'est imposé** |
| `hebergement.md` | `docs/hebergement.md` | Où est quoi, qui gère quoi, données, flux, accès |
| `couts.md` | `docs/couts.md` | Coût mensuel, coût si l'on oublie de détruire |

Avancez-les pendant l'attente du load balancer ; l'infra doit exister pour comparer :

```bash
# Toutes les ressources gérées par Terraform : l'infra, puis le bootstrap
terraform state list                        # chaque ressource facturée a sa ligne dans couts.md
terraform -chdir=bootstrap state list       # le bucket d'état aussi
```

✅ **Critère de réussite :** aucune ressource facturée de ces listes ne manque dans `docs/couts.md` ; chaque composant apparaît dans `docs/hebergement.md` ; l'ADR contient une conséquence **négative** et des sources datées ; aucun secret dans les trois fichiers. Les textes peuvent être terminés après le TP, mais avant la J2.

### Étape C9 : le recréer depuis zéro, puis nettoyer (obligatoire)

**Pourquoi :** Prouver que l'infra se recrée **à partir du code seul**, c'est l'intérêt de l'IaC, puis ne rien laisser tourner : tout ce qui existe se paie.

```bash
# Vider le bucket avant destroy, avec les clés APPLICATIVES pour cette seule commande :
# les clés AWS_* du backend (étape C7) restent en place pour Terraform.
EP=$(terraform output -raw s3_endpoint); B=$(terraform output -raw s3_bucket)
KEY=$(terraform output -raw s3_access_key_id); SECRET=$(terraform output -raw s3_secret_access_key)
AWS_ACCESS_KEY_ID=$KEY AWS_SECRET_ACCESS_KEY=$SECRET aws --endpoint-url "$EP" --region gra s3 rm "s3://$B" --recursive
# Tout détruire, sauf le bootstrap (il a son propre état, dans bootstrap/)
terraform destroy
# Tout recréer à partir du code seul : chronométrez
terraform apply
# L'application répond de nouveau (nouvelle IP publique)
curl -s "$(terraform output -raw app_url)"
# Destruction finale
terraform destroy
# Contrôle : les quatre listes doivent être vides, sinon des ressources restent facturées
openstack server list; openstack volume list; openstack loadbalancer list; openstack floating ip list
```

✅ **Critère de réussite :** les quatre listes sont **vides**. Une IP flottante oubliée continue d'être facturée.

Le bootstrap (bucket d'état et son utilisateur) reste en place : il ne coûte presque rien et sert jusqu'à la fin du module. Si vous le détruisez un jour, **après** le `destroy` de l'infra, videz d'abord le bucket, **toutes versions comprises**, avec les clés du bootstrap : un bucket non vide ne peut pas être supprimé (`BucketNotEmpty`), et le `destroy` du bootstrap supprime les clés avant le bucket.

```bash
# Clés du bootstrap (celles de l'étape C7), nom du bucket d'état et adresse du S3
export AWS_ACCESS_KEY_ID=$(terraform -chdir=bootstrap output -raw aws_access_key_id)
export AWS_SECRET_ACCESS_KEY=$(terraform -chdir=bootstrap output -raw aws_secret_access_key)
B=$(terraform -chdir=bootstrap output -raw bucket); EP=https://s3.gra.io.cloud.ovh.net
# Supprimer chaque version de chaque objet, puis chaque marqueur de suppression
# (sur un bucket versionné, supprimer un objet ne fait qu'ajouter un marqueur)
for q in Versions DeleteMarkers; do
  aws --endpoint-url "$EP" --region gra s3api list-object-versions --bucket "$B" \
      --query "$q[].[Key,VersionId]" --output text |
  while read -r k v; do
    [ "$k" = "None" ] && continue    # liste vide
    aws --endpoint-url "$EP" --region gra s3api delete-object --bucket "$B" --key "$k" --version-id "$v"
  done
done
# Le bucket est vide : le bootstrap peut être détruit
terraform -chdir=bootstrap destroy
```

---

## Pièges fréquents

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| `The request you have made requires authentication` | Mauvais mot de passe, ou `openrc.sh` d'une autre région | Refaire `source openrc.sh` ; vérifier `echo $OS_REGION_NAME` |
| `error getting ovh client: "missing authentication information…"` au `plan` | Variables `OVH_*` absentes du terminal (non ajoutées à `openrc.sh`, ou saisies dans `openrc.sh.example`) | Les ajouter à `openrc.sh`, refaire `source` dans **ce** terminal ; vérifier avec `env \| grep -o '^OVH_[A-Z_]*'` |
| Réseau privé refusé (CLI ou Terraform) | vRack non activé ou non rattaché au projet | Demander à l'enseignant ; vérifier dans l'espace client (Public Cloud > Private Network) |
| VM bloquée en `BUILD`, ou en `ERROR` | Quota atteint, ou flavor indisponible dans la région | `openstack server show <nom> -c fault`, puis un autre flavor |
| `ssh` refusé | Mauvais utilisateur, ou clé absente | Utilisateur `debian` pour une image Debian ; `--key-name` à la création |
| `volume delete` refusé | Volume encore attaché | `server remove volume` d'abord |
| Instances sans nginx, page injoignable | Pas de sortie Internet au démarrage | Gateway créée **avant** les instances (`depends_on`) ; lire `openstack console log show` |
| LB `PENDING_CREATE` pendant longtemps | Provisionnement Octavia (quelques minutes) | Attendre `ACTIVE` avant de tester |
| `Error waiting for openstack_lb_listener_v2 … unexpected state 'ERROR'` | Échec ponctuel d'Octavia en configurant l'écoute (le code n'est pas en cause) ; le statut se lit avec `openstack loadbalancer listener list --loadbalancer <prefix>-lb -c name -c provisioning_status` | Relancer `terraform apply` : l'écoute ratée est remplacée. Si l'échec se répète : `openstack loadbalancer delete --cascade <prefix>-lb`, puis `terraform apply` |
| `Cannot delete Load Balancer … it has children` | Une écoute ratée est restée chez OVHcloud alors que Terraform ne la gère plus | `openstack loadbalancer status show <prefix>-lb` pour la voir, puis `openstack loadbalancer delete --cascade <prefix>-lb` et `terraform apply` |
| Membres `ERROR` / `OFFLINE` | Groupe de sécurité trop strict ou nginx absent | Le LB vient du sous-réseau privé : autoriser 80 depuis `var.subnet_cidr` |
| Volume non monté (page « Volume de données : absent ») | Instances créées avant les volumes (`apply` fait dès l'étape C4) | Recréer les instances : `terraform apply -replace='openstack_compute_instance_v2.web[0]' -replace='openstack_compute_instance_v2.web[1]'` |
| `destroy` bloqué sur le bucket, `BucketNotEmpty` | Le bucket contient encore des objets, ou des versions s'il est versionné (bucket d'état) | Le vider (`aws … s3 rm s3://<bucket> --recursive`) avec les clés applicatives |
| `BucketAlreadyExists` | Les noms de bucket sont globaux | Suffixe unique (le starter utilise l'identifiant du projet) |
| Erreur de checksum avec le backend S3 | Option spécifique AWS | `skip_s3_checksum = true` dans `backend.hcl` |
| `AccessDenied`, ou `403 Forbidden` sur `HeadObject`, au `init` ou au `plan` | Clés `AWS_*` exportées qui ne sont pas celles du bootstrap (souvent les clés applicatives de C6 bis), ou politique du bootstrap absente | Réexporter avec `terraform -chdir=bootstrap output -raw …` ; vérifier `terraform -chdir=bootstrap state list` |
| `AuthorizationHeaderMalformed … the region 'gra11' is wrong; expecting 'gra'` | Région OpenStack mise dans `backend.hcl` | `region = "gra"` dans `backend.hcl` (région S3), `GRA11` reste pour OpenStack |
| `openrc.sh` ou `terraform.tfvars` dans `git status` | `.gitignore` absent ou créé trop tard | Le créer **avant** le premier commit ; si un secret a été poussé, le révoquer |

## Correspondance AWS ↔ OVHcloud (pour vous repérer)

| AWS | OVHcloud / OpenStack |
| --- | --- |
| VPC, subnet | Réseau privé vRack (Neutron), sous-réseau |
| NAT Gateway / Internet Gateway | Gateway OVHcloud (routeur Neutron + SNAT) |
| EC2 | Instance (Nova, KVM) |
| EBS | Volume Block Storage (Cinder) |
| ELB/ALB | Load Balancer (Octavia) |
| Elastic IP | IP flottante (Floating IP) |
| S3 | Object Storage S3 |
| IAM user + policy | Utilisateur Public Cloud + politique S3 |

## Usage de l'IA

Autorisé et encouragé. Avant d'exécuter une commande proposée par un assistant, vérifiez avec `--help` qu'elle existe et fait ce que vous pensez. Tout fichier Terraform généré doit passer `fmt`, `validate`, `tflint` et `checkov`/`trivy` **avant** d'être conservé. Consignez chaque usage dans `docs/journal-ia.md` (modèle : `evaluation/journal-ia.md`) : ce qui a été généré, ce que vous avez corrigé ou rejeté, et comment vous l'avez validé.

## À rendre

**Pendant la journée :**
- `docs/fiche-sujet.md`, **validée** par l'enseignant ;
- un projet OVHcloud **vide** de toute ressource à la fin du TP.

**Rendu 1, avant la J2** : dépôt Git du groupe contenant :
- le code Terraform dans `infra/` (sans secret ni état) et le `README` (comment déployer et détruire) ;
- `docs/note-fournisseur.md` : **une page** sur les ressources créées et ce que fait le fournisseur derrière (hyperviseur, réseau, stockage), nourrie par vos `docs/notes-cli.md` ;
- `docs/adr/0000-hebergeur.md`, `docs/hebergement.md` et `docs/couts.md` : le **dossier d'hébergement**, état à la J1 ;
- `docs/validation.txt` : sorties de `validate`, `tflint` et `checkov`/`trivy` ;
- `docs/journal-ia.md`.

Notation (grille complète : `evaluation/grilles-rendus.md`) :

| Critère | Ce qui est vérifié |
| --- | --- | --- |
| Infra recréable depuis zéro | `terraform apply` puis `destroy` fonctionnels, état distant, aucun secret en clair |
| Réseau et sécurité | Réseau privé, règles de sécurité minimales, moindre privilège |
| Compréhension du fournisseur | Note d'une page : ressources créées et ce que fait le fournisseur derrière (hyperviseur, réseau, stockage) |
| Validation du code généré | Plan, linter et scan passés ; journal IA avec corrections |

Seuls 2 rendus sur 3 sont notés, choisis après coup : celui-ci compte peut-être.