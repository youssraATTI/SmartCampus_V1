# TP7 — Partie Ansible (Samira)

Dossier des playbooks et du rôle `nginx`. L'inventaire `inventaire/hosts.ini` est généré par Terraform.

## Fichiers

- `ansible.cfg` : inventaire, utilisateur `deploy`, clé SSH, Vault
- `site.yml` : play qui appelle le rôle `nginx`
- `group_vars/web/vars.yml` : variables du groupe `web`
- `roles/nginx/` : installation Nginx, page d'accueil, configuration, secret
- `inventaire/hosts.ini.example` : forme attendue de l'inventaire

## Commandes (depuis `infra/tp7/ansible`, sous WSL)

```bash
ansible-inventory --graph
ansible all -m ping
ansible-playbook site.yml --syntax-check
ansible-playbook site.yml
ansible-playbook site.yml
```

La première exécution installe et configure. La seconde doit afficher `changed=0`.

Pages : http://localhost:8081 (web1) et http://localhost:8082 (web2).

Le fichier `.vault_pass` reste local et n'est pas versionné.

