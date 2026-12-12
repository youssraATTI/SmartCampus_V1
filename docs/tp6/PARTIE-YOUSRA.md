# TP6 : partie de Yousra (State, backend S3, .gitignore)

## 1. Le Terraform State (étape 5)

Terraform garde dans un fichier `terraform.tfstate` la liste de ce
qu'il a créé : l'adresse de chaque ressource et ses attributs.
C'est la mémoire de Terraform. Quand on lance `plan`, il compare
trois choses : le code (`.tf`), l'état (`terraform.tfstate`) et
les objets réels (les conteneurs Docker).

Après `apply`, la commande `terraform state list` donne :

```
docker_image.nginx
module.demo.docker_container.web
module.front.docker_container.web
```

Règles : on ne modifie jamais ce fichier à la main, et on ne le
met pas dans Git. Il est propre à la machine et peut contenir des
informations sensibles.

## 2. Le backend distant S3 (étape 7)

Avec un état local, chaque personne a son propre fichier : deux
membres de l'équipe peuvent donc avoir des états différents.
Avec un état distant, tout le monde utilise le même. Amazon S3 est
un service de stockage d'objets : un bucket est un espace de
stockage et une clé identifie un fichier dans ce bucket.

Exemple de configuration (à mettre seulement dans le compte rendu,
aucun bucket réel n'existe) :

```hcl
terraform {
  backend "s3" {
    bucket       = "tp-devops-tfstate"
    key          = "smartcampus/dev/terraform.tfstate"
    region       = "eu-west-3"
    encrypt      = true
    use_lockfile = true
  }
}
```

| Mécanisme | Explication |
|---|---|
| Accès partagé | Même état pour les personnes autorisées. |
| Permissions IAM | On limite qui lit, écrit, et gère le verrou. |
| Versioning S3 | S3 garde les anciennes versions de l'état. |
| `use_lockfile = true` | Crée un objet `.tflock` contre les accès simultanés. |

En situation réelle, la migration demande : un bucket existant, les
autorisations, une sauvegarde de l'état, puis la commande
`terraform init -migrate-state` après ajout du bloc. Nous ne
l'exécutons pas, car notre TP est local.

**Question 1 : que se passe-t-il si deux utilisateurs lancent
`apply` en même temps sur le même état ?**
Sans verrou, les deux écrivent l'état en même temps : l'un peut
écraser le travail de l'autre, et l'état ne correspond plus aux
objets réels. Avec `use_lockfile = true`, le premier prend le
verrou ; le second reçoit une erreur du type « Error acquiring the
state lock » et doit attendre.

**Question 2 : quelle différence entre `.terraform.lock.hcl` et
`.tflock` ?**
`.terraform.lock.hcl` est un fichier du dépôt, créé par
`terraform init` : il enregistre les versions des providers et
leurs empreintes, et on le garde dans Git. `.tflock` est un objet
temporaire créé dans S3 pendant une opération qui modifie l'état,
supprimé à la fin, et jamais versionné.

## 3. Étape 6.2 : pourquoi une variable change plusieurs ressources

La variable `environment` entre dans `local.prefix`
(`smartcampus-dev` devient `smartcampus-test`). Ce préfixe nomme
les deux conteneurs : le plan annonce donc le remplacement des deux
(`front` et `demo`) dans la même opération. L'image Nginx ne change
pas. Changer d'environnement ne crée pas d'état séparé : c'est le
même état. Appliquer ce plan détruirait les conteneurs `dev` pour
créer ceux de `test`.

## 4. Fichier `.gitignore` (étape 8)

Règles ajoutées à la fin du `.gitignore` existant :

```
**/.terraform/
*.tfstate
*.tfstate.*
tfplan*
*.tfplan
*.tfvars
*.tfvars.json
crash.log
```

On garde `.terraform.lock.hcl` dans Git. Vérification avec
`git check-ignore -v infra/terraform/terraform.tfstate`.
