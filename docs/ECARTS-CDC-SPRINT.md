# Écarts CDC / Sprint — refonte UI SmartCampus (v30)

## Livré côté front

- Landing publique `index.html` (hero, fonctionnalités, profils, footer).
- Design system SaaS : navy `#0c2340`, royal `#2563eb`, cartes, sidebar type Acadex.
- Menus **par rôle** (étudiant, professeur, personnel, admin).
- Dashboards par rôle via `app-dashboard.js` (KPI, listes, graphique admin).
- Page **Explorer les salles** avec statuts FR : Disponible / Indisponible / Fermée.
- Auth : login (voir mot de passe, se souvenir), inscription, MDP oublié.
- JWT inchangé — aucun contournement.

## À mettre à jour dans le **cahier des charges**

1. **Point d’entrée** : URL publique `index.html` avant connexion (pas `login.html` seul).
2. **Charte graphique** : annexe UI v30 (`app.css`) — Lucide, pas de bannières pédagogiques.
3. **Professeur** : retirer « valider les demandes étudiantes » si encore écrit — **réservé à l’administrateur** (aligné backend).
4. **Admin** : menu « Journal d’audit » → `admin.html#audit` ; « Paramètres » → profil compte.
5. **Se souvenir de moi** : mémorisation locale de l’e-mail uniquement (pas de refresh token).

## Sprint backlog — ajustements

| Item | Statut |
|------|--------|
| Landing + design system | Done (front) |
| Dashboards 4 rôles | Done (front, données API existantes) |
| Graphiques admin | Bar chart réservations (front) ; occupation détaillée via `occupancy.html` |
| Calendrier visuel étudiant | **Non livré** — story future si exigé au CDC |
| Logo ENSA officiel | **À faire** (assets) |
| Tests E2E UI | Optionnel sprint suivant |

## Fichiers clés

- `frontend/index.html`, `assets/css/app.css?v=30`
- `assets/js/api.js?v=18` (shell + nav)
- `assets/js/app-dashboard.js`