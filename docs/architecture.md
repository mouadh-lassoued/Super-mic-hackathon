# Architecture

## System overview

```text
Participant React ──┐
                    ├── HTTPS / REST / JSON ──> Spring Boot API ──> Supabase PostgreSQL
Admin React ────────┘        (cookies + CSRF)          │
                                                        └──> Resend (transactional email)
```

Two independent React applications in this repo (participant integration shell, admin platform) communicate with one shared Spring Boot REST API; partner teams build additional frontends against the same API. Spring Boot is the only application layer that accesses PostgreSQL or Resend. Since M9 submissions are text blocks plus links; there is no file storage. The experimental registration frontend was removed 2026-12-22; the public registration API remains.

## Confirmed technology stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.2.1, Maven |
| Participant frontend | React 19, Vite 8, TypeScript 7, npm |
| Admin frontend | React 19, Vite 8, TypeScript 7, npm |
| Database | Supabase-hosted PostgreSQL; local PostgreSQL 17 for development |
| Transactional email | Resend |
| Migrations | Flyway |
| Repository | Monorepo, independently buildable frontends |

## Frontend boundaries

- Each frontend is an independent SPA with its own `package.json`, lockfile, development server, build command, and environment configuration.
- Frontends communicate only with the Spring Boot REST API using the base URL from `VITE_API_BASE_URL`.
- React applications never connect directly to PostgreSQL, never contain a Supabase service-role key, and never call Resend directly.
- Frontend visibility is not an authorization mechanism. The backend enforces every business rule and access decision.
- Both apps are functional (participant integration shell, admin dashboard). Each has a per-app API layer with cookie credentials, Problem Details error handling, and CSRF tokens; no shared runtime package. The participant app exposes `src/integration.ts` as the seam for the 3D team's presentation layer. (M7 also shipped a registration form; that app was removed 2026-12-22 — registration is API-only for partner teams.)

## Backend structure

The backend is a modular monolith organized by feature:

- `config` — typed configuration properties (CORS, security, email settings).
- `controller` — HTTP endpoints.
- `service` — business logic and transaction boundaries (future milestones).
- `repository` — persistence access (future milestones).
- `entity` — JPA entities (future milestones).
- `dto` — request/response records.
- `security` — Spring Security configuration and authentication boundaries.
- `exception` — centralized Problem Details error handling.

Cross-cutting rules:

- Flyway owns schema migrations. `spring.jpa.hibernate.ddl-auto` is `validate`.
- Database transactions wrap multi-step business operations.
- All errors use a consistent `ProblemDetail` response shape.
- CORS is an explicit allowlist of frontend origins (the two in-repo apps plus any partner-team origins, configured per environment).

## Supabase PostgreSQL

- Spring Boot connects over JDBC through HikariCP using environment-based settings.
- Production PostgreSQL is hosted on Supabase. Local PostgreSQL is only a development and test dependency.
- The application schema is not exposed through Supabase's auto-generated REST API; Spring Boot owns all data access.
- Supabase Auth is not used. Application authentication and authorization remain in Spring Boot.

## Resend

- Spring Boot calls Resend server-side using an API key from the environment.
- Registration commits the team and code hash before email delivery.
- Failure and retry policy remains an open product decision; see `requirements/OPEN_DECISIONS.md`.

## Realtime behavior

The proposed default is short polling with ETag/If-None-Match:

- Admin dashboard: poll every ~5 seconds and on window focus.
- Participant state: poll every ~10 seconds and on window focus.

Polling is simple and sufficient for approximately 40 teams. Server-Sent Events can be added later if near-instant updates are required.

## Local development

For day-to-day development, `docker compose up -d postgres` starts only PostgreSQL; the backend (`mvn spring-boot:run`) and each frontend run independently on the host.

## Deployment unit (Compose stack)

`compose.yaml` also defines the full deployment stack (added 2026-12-22 for the AWS/EC2 setup): `postgres` + `api` (built from `backend/Dockerfile`, multi-stage Maven → JRE 21, non-root, actuator healthcheck) + `caddy` (ports 80/443, automatic HTTPS, mounts the root `Caddyfile`). The `api` service publishes no ports — only Caddy reaches it, satisfying the "never expose the backend directly" rule. With RDS, set `API_DB_URL`/`API_DB_USERNAME`/`API_DB_PASSWORD` in the root `.env` (mapped to the backend's `DB_*` inside the container; plain `DB_*` stays for host-run dev); the bundled PostgreSQL then remains available but unused. Single `api` replica only (in-memory rate limiting).
