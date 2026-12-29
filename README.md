# SmartCampus — Portail de gestion universitaire

SmartCampus est une application web conçue pour centraliser la gestion académique et l’utilisation des ressources de l’ENSA Khouribga. Elle facilite la consultation des emplois du temps, la réservation des salles et la coordination entre les étudiants, les enseignants, le personnel et l’administration.

Le projet associe les fonctionnalités métier à une chaîne DevOps automatisée, de la gestion du code source jusqu’au déploiement et à la configuration de l’infrastructure.

## Fonctionnalités

| Espace | Principales fonctionnalités |
| --- | --- |
| **Étudiant** | Consultation de l’emploi du temps de sa promotion, recherche de salles, demandes motivées et liste d’attente réservées aux responsables autorisés, historique et notifications. |
| **Professeur** | Consultation du planning d’enseignement, propositions d’ajout, de déplacement ou d’annulation de séances, réservations prioritaires ponctuelles ou récurrentes, notifications. |
| **Personnel** | Gestion des salles et des équipements, organisation des séances, validation ou refus des demandes de réservation et des propositions de cours, statistiques d’occupation et annonces. |
| **Administrateur** | Gestion des utilisateurs, des rôles et des autorisations de réservation, inscription et rattachement des étudiants à leur promotion, activation et récupération de comptes, gestion des ressources, audit, statistiques et exports. |

### Règles métier

- Le catalogue permet de rechercher une salle sur une date et un intervalle horaire choisis librement, en plus des filtres de bâtiment, capacité et équipements. Les salles fermées, les cours et les réservations occupées sont distingués. Les professeurs peuvent aussi voir un créneau faisant l’objet d’une demande étudiante en attente comme « Demande prioritaire possible ». Le créneau sélectionné est repris dans le formulaire ; le serveur contrôle à nouveau les conflits lors de la demande.
- Dans Gestion des salles, le personnel et l’administrateur définissent le délai minimum de réservation (12 h, 24 h ou 7 jours à l’avance). Il est affiché à tous et contrôlé par le serveur lors de la création, de la modification du créneau et de l’inscription en liste d’attente, sans exception pour la priorité professeur. Le catalogue exclut les créneaux trop proches. Les salles sans délai configuré conservent leur fonctionnement initial ; les demandes existantes restent valides.
- Les demandes de réservation nécessitent un motif et une décision du personnel ou de l’administration. Seuls les étudiants explicitement habilités par l’administrateur (délégué, responsable de club ou d’événement) peuvent demander/modifier un créneau ou rejoindre la liste d’attente. Le retrait du droit bloque les nouvelles demandes et la validation des demandes en attente ; les créneaux confirmés restent valides et l’historique reste accessible.
- Une demande de professeur peut concurrencer une demande étudiante encore en attente, mais jamais un créneau confirmé. Le gestionnaire traite d’abord le professeur ; en cas de confirmation, les demandes étudiantes concurrentes sont refusées et leurs auteurs notifiés. Si le professeur est refusé ou annule, les demandes étudiantes restent traitables.
- Pour tester sur une base existante : Administration → Utilisateurs → Modifier la fiche étudiante → Autorisation de réservation. Sur une nouvelle base de laboratoire, le compte étudiant Samira Bennani est initialisé comme délégué. Les nouveaux étudiants sont non autorisés par défaut.
- Les changements de planning proposés par les enseignants sont soumis à validation avant d’être répercutés dans l’emploi du temps des étudiants.
- Les comptes étudiants sont attribués par la scolarité après vérification ; l’inscription directe permet également de définir un mot de passe provisoire.
- Les équipements non fonctionnels sont exclus des équipements disponibles du catalogue.
- Le pilotage distingue le volume de réservations et les heures-salles confirmées, en attente et libres sur la période considérée. Ces indicateurs facilitent la répartition des séances et l’exploitation des salles ; ils ne mesurent pas la présence physique.

## Architecture et technologies

| Composant | Technologie |
| --- | --- |
| Interface web | HTML, CSS et JavaScript |
| Backend et API REST | Java 17, Spring Boot, Spring Security, JWT |
| Persistance | PostgreSQL 16, volumes persistants |
| Documentation API | OpenAPI et Swagger UI |
| Tests et compilation | Maven, JUnit, tests d’intégration |
| CI/CD | Jenkins, GitHub Actions et webhook GitHub |
| Déploiement et infrastructure | Docker, Docker Compose, Kubernetes (Minikube), Terraform, Ansible et Nginx |

Le frontend et l’API sont servis par le même JAR Spring Boot. Le déploiement Docker Compose utilise deux conteneurs : l’application et PostgreSQL. Les différents modes de déploiement réutilisent la même application.

```mermaid
flowchart LR
    U[Utilisateur] --> A[SmartCampus : interface web et API REST]
    A --> B[(PostgreSQL)]
```

## Démarrage rapide

**Prérequis :** Git et Docker Desktop en mode conteneurs Linux, avec Docker Compose récent. Les scripts PowerShell utilisent Docker pour la compilation et les tests.

```powershell
git clone https://github.com/youssraATTI/SmartCampus_V1.git
cd SmartCampus_V1
powershell -NoProfile -File .\ops\verify.ps1
powershell -NoProfile -File .\ops\demo.ps1
docker compose -p campusdemo --env-file .env.demo ps
```

Une fois les services sains, ouvrir :

- [SmartCampus](http://127.0.0.1:8090/index.html)
- [Swagger UI](http://127.0.0.1:8090/swagger-ui/index.html)
- [État de l’API](http://127.0.0.1:8090/api/health)

Les comptes de laboratoire sont initialisés automatiquement. Le script crée un fichier `.env.demo` contenant les secrets locaux s’il n’existe pas. Conserver ce fichier et le volume PostgreSQL pour préserver les données. Les jeux de données sont fictifs ; cette configuration est destinée au laboratoire, pas à la production.

Pour arrêter les conteneurs sans effacer les données :

```powershell
docker compose -p campusdemo --env-file .env.demo stop
```

## Intégration continue et déploiement

Le [Jenkinsfile](Jenkinsfile) définit un pipeline paramétrable : récupération du code, compilation Maven, tests, archivage du JAR et construction de l’image Docker. Les options `MINIKUBE` et `TP7` activent les étapes de déploiement correspondantes. Le webhook GitHub permet le déclenchement automatique après un push sur `main` lorsque Jenkins est configuré et accessible.

| Mode | Architecture | Accès local |
| --- | --- | --- |
| Docker Compose | 1 conteneur applicatif et 1 conteneur PostgreSQL | `8090` |
| Kubernetes / Minikube | 3 pods applicatifs et 1 pod PostgreSQL, Service et PVC | `8091` après port-forward |
| Terraform + Ansible | 2 nœuds Ubuntu conteneurisés, configurés avec Nginx en reverse proxy vers la pile Compose | `8081` et `8082` |

### Kubernetes

Depuis Bash, avec Docker et Minikube installés :

```bash
minikube start --driver=docker
docker build -t smartcampus:integration .
bash ops/minikube.sh
kubectl --context=minikube -n campus-lab get pods
kubectl --context=minikube -n campus-lab port-forward svc/smartcampus 8091:80
```

Voir le [guide Kubernetes](k8s/README-TP5.md). La base Kubernetes est distincte de celle de Compose.

### Provisionnement et configuration automatisés

Terraform provisionne les deux nœuds Ubuntu, maintient l’état de l’infrastructure et génère l’inventaire Ansible. Ansible configure les services Nginx via SSH (ports `2221` et `2222`), déploie la configuration et contrôle les réponses HTTP des deux nœuds.

Pour exécuter ce parcours dans Jenkins, démarrer la pile `campusdemo` sur le même moteur Docker, disposer de Terraform et d’Ansible (Linux ou Ubuntu WSL sous Windows), configurer les identifiants Jenkins `smartcampus-ssh` et `vault-pass` et activer le paramètre `TP7`. Le paramètre `VAULT_DEMO` permet d’utiliser un coffre de laboratoire indépendant. Les secrets privés ne doivent jamais être versionnés.

Les scripts [provision.sh](ops/provision.sh) et [configure.sh](ops/configure.sh) assurent respectivement le provisionnement et la configuration. Le pipeline contrôle les plans Terraform pour éviter une suppression automatique des ressources et exécute les vérifications Ansible ainsi que les tests de santé HTTP.

## Tests, sécurité et persistance

- Tests unitaires et d’intégration Maven, rapports publiés dans Jenkins. La recette automatisée du 28 décembre 2026 a validé **58 tests Maven** (31 tests Surefire et 27 tests Failsafe), sans échec ni erreur.
- Workflow [GitHub Actions](.github/workflows/smartcampus.yml) : compilation, vérification JavaScript et recette automatisée de la pile Docker/PostgreSQL via `ops/smoke.sh`.
- Authentification JWT, mots de passe hachés, contrôles d’accès par rôle, blocage de comptes, récupération à usage unique, journal de sécurité et d’audit.
- Contrôle des conflits de réservation et vérification de la persistance après redémarrage.

La récupération par courriel nécessite une configuration SMTP. Le mode de laboratoire Compose dispose d’une boîte temporaire de récupération locale ; ne pas exposer ce mode ni les codes de récupération en production.

## Organisation du dépôt

| Chemin | Contenu |
| --- | --- |
| `frontend/` | Interfaces et ressources web |
| `src/` | Backend Java et tests |
| `Dockerfile`, `compose.yaml` | Construction et exécution conteneurisée |
| `Jenkinsfile`, `.github/workflows/` | Automatisation CI/CD |
| `k8s/` | Manifests Kubernetes |
| `infra/terraform/`, `infra/terraform-tp7/` | Infrastructure déclarative Terraform |
| `infra/tp7/ansible/` | Inventaire généré, playbook, rôles et configuration Ansible |
| `ops/` | Scripts de lancement, de tests et de déploiement |
| `docs/` | Documentation fonctionnelle et technique |

## Documentation

- [Rapport final SmartCampus (PDF)](docs/Rapport_final_SmartCampus.pdf) : conception, fonctionnalités, architecture, déploiements DevOps et résultats de validation.
- [Logique métier](docs/METIER-PLATEFORME.md)
- [Guide de prise en main et de recette](docs/GUIDE-DEMO-ENSA.md)
- [Contrat API](docs/API-CONTRACT.md)
- [Suivi du projet Jira](https://samira44nafi.atlassian.net/browse/SC)
- [Équipe et historique des contributions](EQUIPE.md)

Projet académique réalisé par Yousra ATTI / Samira Nafi / Aboulaye FANE - ENSA Khouribga · Management et Gouvernance des Systèmes d’Information · Module DevOps.
