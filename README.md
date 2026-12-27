# SmartCampus · branche de validation

Cette version sert les pages et les API depuis le même JAR. Deux conteneurs Compose suffisent (Spring Boot et PostgreSQL). Les identifiants du catalogue de démonstration sont publics. Utiliser uniquement sur un poste de laboratoire avec des données fictives.

## Démonstration Windows

Ouvrir Docker Desktop en mode conteneurs Linux. Depuis PowerShell, dans le dossier du projet, lancer les commandes séparément.

1. `powershell -NoProfile -File .\ops\verify.ps1` lance Maven et Java 17 dans Docker et vérifie les classes Test et IT. Attendre BUILD SUCCESS et vérifier les nombres de tests. Internet est nécessaire au premier lancement.
2. `powershell -NoProfile -File .\ops\demo.ps1` construit le JAR dans Docker, initialise .env.demo si absent, attend la base puis la santé de l’API et ouvre http://127.0.0.1:8090/index.html. Garder .env.demo local pour les prochains démarrages. Le lancement seul ne valide pas les tests.
3. `docker compose -p campusdemo --env-file .env.demo ps` doit afficher deux services sains. En cas d’échec, consulter `docker compose -p campusdemo --env-file .env.demo logs --tail 80 api`.
4. Se connecter avec un compte étudiant du catalogue, réserver une salle libre, puis redemander le même créneau. Vérifier le refus du doublon et la visibilité de la demande côté admin dans une fenêtre privée. Valider et actualiser côté étudiant.
5. `docker compose -p campusdemo --env-file .env.demo restart api` puis vérifier à nouveau la réservation après démarrage. La commande `docker compose -p campusdemo --env-file .env.demo stop` arrête la démo sans supprimer les données. Ne pas supprimer le volume ni le fichier .env.demo.

Sur Linux, `bash ops/smoke.sh` exécute le parcours API et le contrôle de persistance sur un projet jetable indépendant (Docker Compose récent, Python 3, OpenSSL, port 18090). Il supprime uniquement ses propres volumes à la sortie.

## Ce qui est conservé

Avec CAMPUS_PERSISTENT=true, les comptes, compteurs d’échecs, salles, équipements, réservations motivées, séances, propositions de planning et notifications (300 dernières par compte) sont partagés via la table PostgreSQL campus_records (une ligne JSON par objet). Les comptes de démonstration sont initialisés une fois par base. Les anciennes données en mémoire et la table JPA users ne sont pas migrées. Le journal campus_audit conserve les 500 derniers événements. La table campus_reset conserve une empreinte du dernier code par compte, valable 15 minutes et à usage unique. Les entrées expirées sont nettoyées au démarrage et lors des demandes. Sans ce mode, les tests et le lancement Maven local utilisent des données en mémoire.

## Mot de passe oublié en démonstration

Pas de vrai courriel. Compose active CAMPUS_DEMO_MAILBOX uniquement pour le laboratoire local. Après la demande, le responsable du poste récupère le dernier code dans la mémoire temporaire du conteneur avec `docker compose -p campusdemo --env-file .env.demo exec -T api cat /dev/shm/campus-reset`. Ne pas le projeter ni le partager. Le copier avant tout redémarrage. Une nouvelle demande pour le même compte invalide le précédent. La boîte temporaire est commune au poste et ne contient que le dernier envoi. Sur Kubernetes, il faut prévoir un service de distribution avant de proposer cette fonctionnalité.

## Jenkins

Configurer un job Pipeline depuis SCM sur la branche d’intégration. Le Jenkinsfile demande Java 17+, Maven et Docker sur l’agent. Lancer une première fois sans options. Les rapports Surefire et Failsafe et le JAR sont publiés. Le premier lancement rend les paramètres disponibles. Les options suivantes nécessitent un poste de labo dédié.

- MINIKUBE utilise Bash, OpenSSL, Git, kubectl et Minikube démarré sur le même agent. Voir k8s/README-TP5.md.
- TP7 nécessite un agent Linux local persistant, la même instance Docker que le projet campusdemo en marche, Bash, SSH, Python 3, curl, Terraform, Ansible et ansible-lint. Créer dans Jenkins les identifiants smartcampus-ssh (clé SSH privée sans phrase de passe, utilisateur deploy) et vault-pass (fichier du mot de passe correspondant au Vault chiffré de l’équipe). Aucun secret privé dans Git. Utiliser un job de confiance, sans exécution de PR externes avec ces identifiants.
- Terraform crée deux nœuds Ubuntu locaux, exporte hosts.ini vers infra/tp7/ansible et conserve son état dans ~/.smartcampus-lab. Toute suppression prévue bloque le script avant apply. Ansible installe Nginx et relaie les requêtes vers le service api de campusdemo sur les ports 8081 et 8082. SSH utilise 2221 et 2222. Libérer ces ports du TP6 avant de lancer. Vérifier les empreintes SSH en cas de changement de serveur. Relancer pour contrôler changed=0.
- Le TP6 initial reste dans infra/terraform. Les fichiers du TP7 sont adaptés des contributions des PR 46, 47 et 48. Leur historique de revue reste distinct.

## Vérifier le déclenchement automatique de SmartCampus-Final

1. Vérifier que le webhook GitHub pointe vers le chemin `/github-webhook/` du tunnel actif et que Jenkins écoute les événements GitHub pour la branche d’intégration.
2. Après un nouveau push, vérifier la livraison dans GitHub puis ouvrir la console du build Jenkins sans le lancer manuellement.
3. Vérifier que GitHub a déclenché le build et que la révision récupérée correspond au commit envoyé. Une livraison réussie seule ne prouve pas le déclenchement. Les étapes Minikube et TP7 sont désactivées par défaut.

## Soutenance de dix minutes

1. Yousra (1 min) présente le besoin, le ticket Jira et la branche.
2. Samira (3 min) montre la réservation, le conflit et la validation côté administration.
3. Fané (2 min) montre PostgreSQL, la reprise et les résultats des tests.
4. Yousra (3 min) explique les étapes Jenkins et montre le déploiement effectivement vérifié. Distinguer les trois Pods Kubernetes des deux nœuds Terraform.
5. Équipe (1 min) présente les limites. Ne présenter comme exécutés que les contrôles réellement réussis et conserver les captures de secours.


## Scolarité et disponibilité

- SC-2 · La scolarité attribue une adresse de portail après vérification au guichet. Dans Scolarité, traiter une demande ou inscrire directement un étudiant. Les identifiants ne créent pas de boîte mail universitaire. Pour un compte étudiant existant, le rattachement conserve son mot de passe. Lors d’une inscription directe, l’administrateur peut saisir un mot de passe provisoire (8 caractères minimum) transmis en personne ; sinon le code d’activation est généré. Le mot de passe est haché, non renvoyé par l’API, et modifiable dans Mon profil. Il n’a pas d’expiration spécifique.
- SC-13 et SC-21 · Filtrer le catalogue par capacité et équipement. Le personnel et les administrateurs peuvent exporter toutes les salles depuis Gestion des salles.
- SC-30 · Deux comptes étudiants distincts sont nécessaires. Réserver une salle avec le premier. Avec le second, demander le même créneau et rejoindre la liste. Vérifier les alertes après redémarrage. Annuler ou déplacer la première réservation et vérifier la notification. Tous les inscrits concernés sont avertis, sans priorité ni réservation automatique.
- SC-35 et SC-39 · Vérifier la notification chez le titulaire après annulation par un admin. Après changement de rôle, se reconnecter. Les copies par e-mail nécessitent un serveur SMTP et l’option du profil activée. Les codes de récupération sont indépendants de cette préférence.

## Recette des fonctionnalités de Yousra

- SC-25 · Dans Réservations, modifier les horaires d'une occurrence future dans la même salle. Un étudiant ou un professeur repasse par la validation. Vérifier le refus en cas de chevauchement.
- SC-32 · Le professeur consulte les séances programmées depuis Cours et planning. Les réservations ordinaires sont exclues du calcul. Les propositions de séance supplémentaire, déplacement et absence doivent être approuvées par le personnel ou l’administration.
- Les réservations étudiantes et enseignantes exigent un motif et restent en attente jusqu’à confirmation. Le personnel ou l’administrateur peut aussi les refuser.
- Équipements : inventaire par salle, état fonctionnel, panne, maintenance, remplacement ou retrait. Le catalogue affiche uniquement les équipements fonctionnels.
- Emplois du temps : quatre semaines préprogrammées par semestre enseigné (MGSI, GI, IID, années 1–3 ; S6 PFE). Les semaines déjà initialisées sont conservées.
- Occupation confirmée : heures-salles affectées aux cours et réservations confirmées / capacité en heures-salles d’ouverture des salles ouvertes, sur 7 jours à partir d’aujourd’hui (lun.–ven. 8 h–18 h, sans jours fériés). Les graphiques par salle et par jour distinguent confirmé, en attente et libre, sans double comptage. Ce KPI ne mesure pas la présence réelle.
- SC-36 · Administration > Journal de sécurité > Comptes bloqués. Débloquer rétablit l'accès. Réinitialiser génère un code temporaire à usage unique. Vérifier l'identité du demandeur avant toute remise. En mode Docker de démonstration seul le dernier code est conservé temporairement dans le conteneur. Ne pas utiliser ce mode en production.
- SC-38 · Personnel et administration publient une annonce pour tout le campus depuis Notifications. La messagerie interne est active par défaut. Pour ajouter le courrier électronique, configurer Spring Mail sur le serveur (SPRING_MAIL_HOST, SPRING_MAIL_PORT, authentification et TLS selon le fournisseur, CAMPUS_MAIL_FROM). Utiliser des secrets externes. Le code de récupération est alors remis par courriel uniquement. Ne jamais envoyer de mot de passe.
- SC-40 et SC-44 · L'administrateur consulte la vue globale et exporte un CSV depuis Statistiques. La consultation et l'export sont journalisés.
- SC-52 · Avec Compose, ouvrir [Swagger UI](http://localhost:8090/swagger-ui/index.html) ou le [document OpenAPI](http://localhost:8090/v3/api-docs). Pour une route protégée, utiliser Authorize avec un jeton de session de test. Les opérations exécutées depuis Swagger modifient réellement les données. Revoir les routes avec l'équipe.
