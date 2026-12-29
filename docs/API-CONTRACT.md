# Contrat API consommé par le frontend SmartCampus

Document pour **Usra / Fane** (backend + BDD). Le front est pret ; chaque ligne doit renvoyer JSON et codes HTTP indiques.

Base Compose : `http://127.0.0.1:8090` (même origine pour le front et les API).  
Auth : `Authorization: Bearer <JWT>` sauf endpoints publics.

## AUTH — `AccountController` / `AuthController`

| Methode | Chemin | Corps | Reponse |
|---------|--------|-------|---------|
| POST | `/api/auth/login` | `{ email, password }` | 200 `{ token, role }` ; 401 `{ message }` |
| POST | `/api/auth/register` | — | 403 : inscription via la scolarité |
| POST | `/api/auth/forgot-password` | `{ email }` | 200 message generique |
| POST | `/api/auth/reset-password` | `{ token, newPassword }` | 200 / 400 |
| GET | `/api/student/home` | — | 200 `{ label, ... }` (JWT etudiant+) |
| GET | `/api/bookings/courses` | — | 200 (JWT prof+) |

## USER

| Methode | Chemin | Corps | Reponse |
|---------|--------|-------|---------|
| GET | `/api/profile` | — | 200 `{ email, role, notifications? }` |
| PUT | `/api/profile/password` | `{ currentPassword, newPassword }` | 200 / 400 |
| PUT | `/api/profile` | `{ notificationsEnabled?: boolean }` | 200 (optionnel) |
| GET | `/api/profile/notifications` | — | 200 `{ items: [{ id?, subject, body, at, read? }], unreadCount? }` |
| POST | `/api/profile/notifications/read-all` | `{}` | 200 (optionnel) |

## ROOM (SC-40, SC-42, SC-43+)

| Methode | Chemin | Query | Reponse |
|---------|--------|-------|---------|
| GET | `/api/rooms` | `availableOnly`, `building?`, `minCapacity?`, `equipment?`, `start?`, `end?` | 200 `{ rooms[], count }` ; 400 créneau invalide |
| GET | `/api/rooms/{id}` | `start?`, `end?` | 200 fiche salle ; 400 créneau invalide ; 404 |
| POST | `/api/admin/rooms` | corps salle | 200 (PERSONNEL/ADMIN) ; 409 identifiant déjà utilisé |
| PUT | `/api/admin/rooms/{id}` | corps salle | 200 ; 404 salle inexistante |
| DELETE | `/api/admin/rooms/{id}` | — | 200 ; 404 salle inexistante ; 409 cours, réservation active ou liste d’attente à venir |
| PATCH | `/api/admin/rooms/{id}/status` | `{ available: boolean }` | 200 SC-47 |

Champs salle attendus par le front : `id`, `name`, `building`, `floor`, `capacity`, `available`, `equipment[]`, `manager`, `bookingRules`, `minAdvanceHours`. Le délai est numérique : 12, 24, 168 (7 jours), ou 0 (aucun délai). Seuls ADMIN/PERSONNEL peuvent le modifier ; une valeur omise préserve le délai existant. Les anciennes salles sans délai sont lues comme 0.

Si `start` et `end` sont fournis ensemble (ISO local, début futur et fin strictement postérieure), la réponse ajoute `slotStatus` (`FREE`, `PRIORITY`, `PENDING`, `RESERVED`, `COURSE`, `CLOSED`, `LEAD_TIME` (début trop proche pour le délai de la salle)) et `slotAvailable` (vrai si `FREE` ou, pour le professeur, `PRIORITY`). `available` reste le statut d'ouverture de la salle. Pour la liste, `availableOnly=true` filtre selon le créneau ou, sans dates, selon l'ouverture. Les identités des occupants ne sont pas divulguées. La disponibilité ne confère pas l'autorisation de réserver ; celle-ci, les conflits et le délai minimum sont revérifiés au POST. Le PUT contrôle le délai si le créneau ou la salle change ; une demande existante n’est pas annulée par un changement de délai.

## BOOK (SC-51, SC-57, SC-59)

| Methode | Chemin | Corps / query | Reponse |
|---------|--------|---------------|---------|
| GET | `/api/bookings` | `period=upcoming\|past\|cancelled\|all`, `status?` | 200 `{ bookings: [{ id, roomId, start, end, status, userEmail?, recurring?, reason }] }` |
| POST | `/api/bookings` | `{ roomId, start, end, recurring?, assigneeEmail?, reason }` | 201 ; **assigneeEmail** obligatoire si **ADMIN** |
| PUT | `/api/bookings/{id}` | `{ roomId, start, end, reason }` | 200 ; 409 conflit |
| DELETE | `/api/bookings/{id}` | — | 200 annulation |
| POST | `/api/bookings/{id}/validate` | `{}` | 200 (ADMIN ou PERSONNEL, demandes PENDING) |
| POST | `/api/bookings/{id}/reject` | `{}` | 200 (ADMIN ou PERSONNEL, demandes PENDING) |
| GET | `/api/bookings/review` | — | 200 (ADMIN ou PERSONNEL) |

`start` / `end` : ISO local. `reason` est obligatoire (1–500 caractères). Les demandes étudiantes et enseignantes sont PENDING ; REJECTED et CANCELLED libèrent le créneau.

## Cours et équipement

| Méthode | Chemin | Accès / corps |
|---|---|---|
| GET | `/api/school/me` | Modules et séances filtrés par rôle |
| POST | `/api/school/sessions` | `{ action, target?, group, module, semester, type, room, start, end, reason }` ; proposition professeur, décision directe personnel/admin |
| GET | `/api/school/proposals` | Professeur (ses demandes), personnel/admin |
| POST | `/api/school/proposals/{id}` | `{ approve: boolean }` ; personnel/admin |
| GET | `/api/admin/equipment` | Personnel/admin |
| POST | `/api/admin/equipment` | `{ name, roomId, status, notes }` ; personnel/admin |
| PUT | `/api/admin/equipment/{id}` | Même corps ; personnel/admin |

Statuts d'équipement : FUNCTIONAL, BROKEN, MAINTENANCE, REPLACE, RETIRED. Pour les détails exacts, consulter Swagger à `/swagger-ui/index.html`.

## ADMIN (SC-72, audit)

| Methode | Chemin | Reponse |
|---------|--------|---------|
| GET | `/api/admin/dashboard` | `{ users, rooms, activeBookings, auditEvents }` |
| GET | `/api/admin/occupancy` | `{ totalActiveBookings, totalRooms?, byBuilding{}, byRoom{} }` |
| GET | `/api/admin/users` | `{ users: [{ email, role, locked }] }` |
| POST | `/api/admin/users` | `{ email, password, role }` |
| POST | `/api/admin/users/lock` | `{ email }` |
| POST | `/api/admin/users/unlock` | `{ email }` |
| PUT | `/api/admin/users/role` | `{ email, role }` |
| GET | `/api/admin/audit` | `{ events: [{ type, userEmail, details, at? }] }` |

## Securite

- 401 token manquant / invalide.
- 403 role insuffisant (le front redirige vers `forbidden.html` sur pages protegees).

## CORS

Autoriser l’origine du front (`http://localhost:5500`, `127.0.0.1:5500`).