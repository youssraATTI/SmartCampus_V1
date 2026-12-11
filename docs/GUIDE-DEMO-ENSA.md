# Guide demo SmartCampus — test A a Z

## 1. Demarrer

```powershell
cd C:\Users\poste\Desktop\SmartCampus_V1
.\START-SMARTCAMPUS.ps1
```

Attendre **Started SmartCampusApplication** dans la fenetre Maven.  
Ouvrir l'URL affichee (ex. `http://127.0.0.1:5501/login.html`) **Ctrl+F5**.

Test API automatique :

```powershell
.\TEST-DEMO-FLOWS.ps1
```

## 2. Comptes demo (DemoCatalog)

| Role | E-mail | Mot de passe |
|------|--------|--------------|
| Etudiant | samira.bennani@ensa.ma | Samira2026! |
| Professeur | dr.elamine.hajji@ensa.ma | Prof2026! |
| Personnel | youssra.atti@ensa.ma | Youssra2026! |
| Admin | admin@ensa.ma | admin12345 |

Si **compte bloque** : redemarrer l'API (Ctrl+C Maven) — compteur SC-13 en memoire.

**Connexion front** : `login.html` affiche l'etat API (vert/rouge). Sans API demarree, le bouton « Se connecter » ne peut pas fonctionner.

**Tests automatiques** : `.\TEST-DEMO-FLOWS.ps1` (API + 4 roles + salles + utilisateurs).

## 3. Parcours par role

### Etudiant

1. **Connexion** → demo Etudiant → tableau de bord  
2. **Salles** → rechercher Batiment A → fiche **A-204** → Reserver  
3. **Reservations** → nouvelle demande → statut **En attente** → filtre A venir  
4. **Notifications** → message confirmation  
5. **Profil** → changer MDP (optionnel)

### Professeur

1. Connexion demo Professeur  
2. **Reservations** → creer creneau **recurrent** → **Confirmer** demande etudiant  
3. **Salles** → consultation

### Personnel

1. Connexion demo Personnel  
2. **Occupation campus** → stats par batiment  
3. **Gestion salles** → modifier salle → **Fermer/Rouvrir** (SC-47) → ajouter salle test → supprimer (si vide)

### Admin

1. Connexion demo Admin  
2. **Administration** → stats → creer utilisateur → changer role → verrouiller/debloquer  
3. **Journal audit** → filtre  
4. Toutes les pages personnel + validations reservations

## 4. Boutons critiques a verifier

| Page | Action | API |
|------|--------|-----|
| bookings | Envoyer / Annuler / Modifier / Confirmer | POST/DELETE/PUT/POST validate |
| manage-rooms | Enregistrer / Supprimer / Fermer | POST/PUT/DELETE/PATCH status |
| admin | Creer user / Role / Lock | POST/PUT/POST lock-unlock |
| register | Creer compte | POST register |
| forgot/reset | MDP oublie | POST forgot + reset |

## 5. Probleme « Erreur serveur » sur reservations

Le front appelle `/api/bookings`. Il faut l'**API complete** (branche avec `BookingController`).  
Apres `git checkout` du dossier `src/` sprint, **redemarrer Maven** pour recompiler.