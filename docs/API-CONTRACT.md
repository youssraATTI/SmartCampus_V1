# Contrat API consommé par le frontend SmartCampus

Document pour **Usra / Fane** (backend + BDD). Le front est pret ; chaque ligne doit renvoyer JSON et codes HTTP indiques.

Base : `http://127.0.0.1:8080` ou `8081` (voir `assets/js/api-config.js`).  
Auth : `Authorization: Bearer <JWT>` sauf endpoints publics.

## AUTH — `AccountController` / `AuthController`

| Methode | Chemin | Corps | Reponse |
|---------|--------|-------|---------|
| POST | `/api/auth/login` | `{ email, password }` | 200 `{ token, role }` ; 401 `{ message }` |
| POST | `/api/auth/register` | `{ email, password }` | 201 / 400 / 409 |
| POST | `/api/auth/forgot-password` | `{ email }` | 200 message generique |
| POST | `/api/auth/reset-password` | `{ token, newPassword }` | 200 / 400 |
| GET | `/api/student/home` | — | 200 `{ label, ... }` (JWT etudiant+) |
| GET | `/api/professor/courses` | — | 200 (JWT prof+) |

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
| GET | `/api/rooms` | `availableOnly`, `building?`, `minCapacity?`, `equipment?` | 200 `{ rooms[], count }` |
| GET | `/api/rooms/{id}` | — | 200 fiche salle ; 404 |
| POST | `/api/admin/rooms` | corps salle | 201 (PERSONNEL/ADMIN) |
| PUT | `/api/admin/rooms/{id}` | corps salle | 200 |
| DELETE | `/api/admin/rooms/{id}` | — | 200 / 409 |
| PATCH | `/api/admin/rooms/{id}/status` | `{ available: boolean }` | 200 SC-47 |

Champs salle attendus par le front : `id`, `name`, `building`, `floor`, `capacity`, `available`, `equipment[]`, `manager`, `bookingRules`.

## BOOK (SC-51, SC-57, SC-59)

| Methode | Chemin | Corps / query | Reponse |
|---------|--------|---------------|---------|
| GET | `/api/bookings` | `period=upcoming\|past\|cancelled\|all`, `status?` | 200 `{ bookings: [{ id, roomId, start, end, status, userEmail?, recurring? }] }` |
| POST | `/api/bookings` | `{ roomId, start, end, recurring?, assigneeEmail? }` | 201 ; **assigneeEmail** obligatoire si **ADMIN** |
| PUT | `/api/bookings/{id}` | `{ roomId?, start, end }` | 200 ; 409 conflit |
| DELETE | `/api/bookings/{id}` | — | 200 annulation |
| POST | `/api/bookings/{id}/validate` | `{}` | 200 (ADMIN, demandes PENDING) |

`start` / `end` : ISO local ou `yyyy-MM-ddTHH:mm:ss`.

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