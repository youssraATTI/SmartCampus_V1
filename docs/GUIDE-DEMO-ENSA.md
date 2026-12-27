# SmartCampus — recette finale

## Démarrer sous Windows

Dans le dossier local de SmartCampus, après ouverture de Docker Desktop :

```powershell
git pull --ff-only origin feature/smartcampus-final-integration
powershell -NoProfile -ExecutionPolicy Bypass -File .\ops\demo.ps1
```

Attendre que les deux services Compose soient sains, puis ouvrir http://127.0.0.1:8090 et actualiser avec Ctrl+F5. Conserver .env.demo et le volume PostgreSQL. Le mot de passe modifié ou un compte bloqué reste dans la base ; le redémarrage ne le réinitialise pas. L'administration peut débloquer le compte ou générer un code de récupération.

## Parcours par rôle

- **Étudiant** : vérifier la promotion et l'emploi du temps par semestre/semaine, saisir le motif et envoyer une demande de réservation. Contrôler le conflit, l'historique et les notifications.
- **Professeur** : consulter son planning ; demander un ajout ou un déplacement, ou signaler une absence. Le planning est inchangé avant l'approbation. Vérifier le statut de sa demande. Réservations : demander, modifier, annuler, éventuellement créer une série. Le professeur ne peut pas confirmer.
- **Personnel** : dans Réservations, confirmer ou refuser une demande motivée. Dans Cours et planning, programmer une séance et traiter les propositions. Dans Équipements, ajouter un vidéoprojecteur, l'affecter à une salle et le mettre en maintenance. Vérifier que le filtre de disponibilité du catalogue ne le propose plus. Consulter les statistiques.
- **Administrateur** : mêmes droits de gestion, plus Scolarité, CRUD utilisateurs, inscription directe avec mot de passe provisoire facultatif (ou code d’activation), déblocage, sécurité, audit et export. Vérifier le graphique des réservations par salle et les graphiques d’occupation par salle et par jour. Les heures confirmées, en attente et libres s’additionnent à la capacité d’ouverture ; choisir une salle avec des heures libres puis vérifier son créneau exact.

## Cas de recette croisés

| Cas | Résultat attendu |
|---|---|
| Demande sans motif | Refus |
| Deux demandes au même créneau | Conflit |
| Professeur ou étudiant tente de valider | Refus d'accès |
| Personnel confirme | Statut confirmé et notification au titulaire |
| Personnel refuse | Statut refusé, créneau libéré |
| Professeur propose une séance | En attente de validation |
| Personnel approuve | Séance visible dans la promotion et notification |
| Salle ou enseignant déjà occupé | Refus lors de l'approbation |
| Équipement en panne | Plus affiché parmi les équipements fonctionnels de la salle |

Les comptes de laboratoire sont indiqués dans DemoCatalog et dans les instructions de lancement. Si les mots de passe ont été modifiés, utiliser les valeurs locales à jour. Les tests automatisés complets se trouvent dans GitHub Actions (Maven puis ops/smoke.sh).
