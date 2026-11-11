# Social Media Admin & Moderation Dashboard

Independent web app (React + Vite + TypeScript + Tailwind v4). It does not touch the Flutter app.

## Status
| Phase | State |
|---|---|
| 1 Setup, layout, login, protected routes, API client | **Done** (builds, unit-tested) |
| 2 Dashboard | Stat cards + date filter wired to `GET /api/admin/dashboard/overview`; charts/widgets pending |
| 3 Reports (list, filters, investigation page, workflow) | **Done** end to end (UI verified in browser against live admin-service + social-service) |
| 4 Users (list, detail, warn/suspend/ban/restrict/restore, sessions, notes) | **Done**; enforcement verified against live auth + social services |
| 5 Content moderation: posts and comments | **Done** (hide/remove/restrict/restore, enforced in social-service); chats, groups, stories not started |
| 5b Chat moderation (reports, gated + audited evidence, message removal) | **Done** backend + UI; the Flutter app does not yet offer "report message" |
| 5c Stories + groups moderation | **Done** (stories: remove/restore with evidence retention; groups: restrict/suspend/restore enforced in chats-service) |
| 6–8 | Not started. Sidebar routes show an explicit "not implemented" page; no fake data anywhere |
| Backend `admin-service` (auth, RBAC, audit, admin mgmt, dashboard overview, migration V1) | **Done** at `backend/admin-service`; login works end to end. Moderation modules not built |

## Run
```bash
cd frontend
cp .env.example .env
npm install
npm run dev        # http://localhost:5174, proxies /api to VITE_DEV_PROXY_TARGET
npm test           # vitest
npm run build      # production bundle in dist/
```
Environment variables: see `frontend/.env.example`.

## Security notes
Access token is kept in memory only; refresh token is an httpOnly cookie. Route guards are UX only — the backend must authorize every call.

## Backend (admin-service)
Requires JDK 17+ and MySQL. From `backend/`:
```bash
export ADMIN_DB_PASSWORD=...  ADMIN_JWT_SECRET=<32+ random chars, different from the mobile jwt.secret>
export INTERNAL_SERVICE_SECRET=<same value the other services use>
export ADMIN_BOOTSTRAP_EMAIL=you@example.com ADMIN_BOOTSTRAP_PASSWORD=<12+ chars>   # first run only, then unset
export ADMIN_COOKIE_SECURE=false   # local http only; must be true in production
mvn -pl admin-service spring-boot:run     # Flyway creates admin_db tables + roles/permissions
```
Env vars: `ADMIN_DB_URL, ADMIN_DB_USER, ADMIN_DB_PASSWORD, ADMIN_JWT_SECRET, ADMIN_COOKIE_SECURE, ADMIN_ALLOWED_ORIGINS, ADMIN_BOOTSTRAP_EMAIL, ADMIN_BOOTSTRAP_PASSWORD, INTERNAL_SERVICE_SECRET, AUTH_SERVICE_URL, SOCIAL_SERVICE_URL, CHATS_SERVICE_URL`. Gateway needs `ADMIN_SERVICE_URL`.
