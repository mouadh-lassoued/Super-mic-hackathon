# Super Mario Hackathon Platform

Monorepo for the Super Mario Hackathon platform: a Spring Boot REST API, two independent React frontends (participant integration shell, admin platform), and shared project documentation.

The platform supports approximately 40 teams during a 24-hour hackathon. All business rules, authentication, authorization, database access, and email delivery live in the backend. Frontends only communicate with the backend REST API. Since M9 (2026-12-22) submissions are structured text blocks plus links — there are no file uploads or file storage. The experimental registration frontend was removed the same day; the public registration API remains for partner teams to build against.

## Monorepo structure

```text
.
├── backend/           Spring Boot REST API (Java 21, Maven, PostgreSQL, Flyway)
├── participant/       React participant integration shell (Vite, TypeScript)
├── admin/             React admin platform — the event frontend (Vite, TypeScript)
├── docs/              Architecture, database, API, security, and roadmap documentation
│   └── requirements/  Product requirements and project context
├── .env.example       Environment variable reference (no real secrets)
├── compose.yaml       PostgreSQL for dev; full stack (postgres + api + caddy) for deployment
├── Caddyfile          Edge proxy / automatic HTTPS for the deployed API hostname
└── README.md
```

Each frontend is independently installable, runnable, buildable, and deployable. There is no shared frontend runtime package or component library.

## Prerequisites

- Java 21 (the build uses `--release 21`; a newer JDK can compile it)
- Maven 3.10+
- Node.js 22.12+ (required by Vite 8)
- npm 10+
- Docker with Docker Compose (for local PostgreSQL and Testcontainers-based backend tests)

## Technologies

| Area | Choice |
|---|---|
| Backend | Java 21, Spring Boot 4.2.1, Maven |
| Backend starters | WebMVC, Data JPA, Validation, Security, Session JDBC, Actuator, Flyway |
| Database | PostgreSQL 17 locally; Supabase-hosted PostgreSQL in production |
| Migrations | Flyway |
| Frontends | React 19.3, Vite 8.4, TypeScript 7.0, oxlint |
| Package manager | npm (one lockfile per frontend) |
| Local dependencies | Docker Compose (`postgres:17-alpine`) |

## Environment configuration

Copy `.env.example` to `.env` at the repository root and replace placeholders as needed:

```bash
cp .env.example .env
```

`.env` files are ignored by Git. Never commit real credentials. The backend does not automatically read the root `.env`; either export the variables into the shell or rely on the local defaults in `backend/src/main/resources/application.yml`, which match `compose.yaml`.

Backend environment variables:

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` — PostgreSQL connection.
- `SERVER_PORT` — backend HTTP port (default `8080`).
- `CORS_ALLOWED_ORIGINS` — comma-separated allowed frontend origins.
- `TEAM_CODE_PEPPER` — server-side HMAC pepper for team verification codes.
- `TEAM_CODE_ENCRYPTION_KEY` — Base64-encoded 32-byte AES-256-GCM key for temporary code ciphertext.
- `ADMIN_EMAIL`, `ADMIN_PASSWORD` — optional bootstrap admin account. When both are set, the backend creates the admin at startup if the email does not already exist; the password is stored as a BCrypt hash. Leave blank to disable bootstrap (production uses `docs/runbooks/admin-seed.sql`).
- `COOKIE_SECURE` — set to `true` when serving over HTTPS so admin and participant cookies are marked `Secure`.
- `ADMIN_SESSION_TIMEOUT`, `PARTICIPANT_SESSION_COOKIE_MAX_AGE` — admin Spring Session timeout (default `12h`) and participant cookie/session lifetime (default `30d`).
- `ADMIN_LOGIN_MAX_ATTEMPTS`, `ADMIN_LOGIN_RATE_LIMIT_WINDOW`, `PARTICIPANT_VERIFY_MAX_ATTEMPTS`, `PARTICIPANT_VERIFY_RATE_LIMIT_WINDOW`, `REGISTRATION_MAX_ATTEMPTS`, `REGISTRATION_RATE_LIMIT_WINDOW` — failed-attempt rate limits.
- `FORWARD_HEADERS_STRATEGY` — proxy-aware client-IP resolution (`framework` behind a trusted edge proxy).
- `RESEND_API_KEY`, `RESEND_FROM_EMAIL`, `RESEND_BASE_URL` — Resend transactional email configuration.
- `EMAIL_AUTO_DISPATCH`, `EMAIL_SCHEDULER_ENABLED`, `EMAIL_DISPATCH_INTERVAL_MS`, `EMAIL_MAX_ATTEMPTS`, `EMAIL_RETRY_BASE_DELAY_SECONDS` — email dispatch and retry behavior.

Frontend environment variables:

- Each app reads `VITE_API_BASE_URL` from its own `.env` file (see each app's `.env.example`).
- Only the public backend base URL belongs in frontend environment files. Never put database credentials or Resend API keys in frontend code or `VITE_*` variables.

## Local development

### 1. Start local PostgreSQL

```bash
docker compose up -d postgres
docker compose ps
```

Stop it with `docker compose down`. Use `docker compose down -v` to remove the local data volume. Local PostgreSQL is only for development and testing; production uses hosted PostgreSQL (Supabase or AWS RDS).

The full stack (`docker compose up -d --build`) starts PostgreSQL + the backend image (`backend/Dockerfile`) + Caddy (80/443, automatic HTTPS via the root `Caddyfile`). This is the deployment unit for EC2; see `docs/runbooks/deployment.md`. The `api` service publishes no ports — only Caddy reaches it.

### 2. Start the backend

```bash
cd backend
mvn spring-boot:run
```

If you want to load the root `.env` explicitly:

```bash
set -a
source .env
set +a
cd backend
mvn spring-boot:run
```

Health endpoints:

- `GET http://localhost:8080/api/v1/health`
- `GET http://localhost:8080/actuator/health`

To enable admin login locally, set `ADMIN_EMAIL` and `ADMIN_PASSWORD` before starting the backend (for example via `source .env`). The bootstrap admin is created only when the email is absent; restarting with a different password does not overwrite an existing account.

Flyway runs the database migrations on startup. The JPA setting is `ddl-auto: validate`; schema changes must use Flyway migrations.

### 3. Start each frontend independently

Participant (port `5174`):

```bash
cd participant
cp .env.example .env
npm install
npm run dev
```

Admin (port `5175`):

```bash
cd admin
cp .env.example .env
npm install
npm run dev
```

Each app has its own `package.json` and lockfile; run `npm install` inside each app directory.

## Builds, tests, and checks

Backend compilation, tests, and packaging:

```bash
cd backend
mvn test
mvn package
```

The backend tests use Testcontainers and require Docker. They start PostgreSQL 17, run Flyway, and cover registration validation/duplicates/rollback/concurrency, mocked Resend dispatch/retry, admin login/logout and JDBC sessions, participant code verification and hashed device sessions, session revocation, CSRF, rate limiting, admin team/member management with 3–5 limits, phase access and bulk unlock safeguards, text-block + link submissions with validation and versioning, resubmission rules, admin review immutability, concurrent submissions, score bounds/attribution/audit, dashboard aggregates and ETag polling, team deletion cascade, and audit log access.

Frontend checks (run independently per app):

```bash
cd participant   # or admin
npm run lint
npm run test
npm run build
```

Frontend tests use vitest + Testing Library (jsdom) and mock the API layer; they do not require the backend or Docker.

Docker Compose configuration validation:

```bash
docker compose config
```

## Available development commands

| Location | Command | Purpose |
|---|---|---|
| Root | `docker compose up -d postgres` | Start local PostgreSQL |
| Root | `docker compose down` | Stop local PostgreSQL |
| Root | `docker compose config` | Validate Compose configuration |
| `backend/` | `mvn spring-boot:run` | Run the Spring Boot API |
| `backend/` | `mvn test` | Compile and run backend tests |
| `backend/` | `mvn package` | Build the backend executable JAR |
| `participant/` | `npm run dev` | Start participant frontend on port 5174 |
| `participant/` | `npm run build` | Type-check and build participant frontend |
| `admin/` | `npm run dev` | Start admin frontend on port 5175 |
| `admin/` | `npm run build` | Type-check and build admin frontend |
| Any frontend | `npm run lint` | Run oxlint |
| Any frontend | `npm run test` | Run vitest component/unit tests |
| Any frontend | `npm run preview` | Preview the production build |

## Documentation

- [`docs/architecture.md`](docs/architecture.md) — architecture and integration boundaries
- [`docs/database.md`](docs/database.md) — PostgreSQL schema and ER diagram
- [`docs/api-contract.md`](docs/api-contract.md) — REST API contract (frozen as of M9)
- [`docs/api-reference.md`](docs/api-reference.md) — team-facing integration reference (member phone required)
- [`docs/security.md`](docs/security.md) — authentication, authorization, and security design
- [`docs/roadmap.md`](docs/roadmap.md) — implementation milestones and test strategy
- Milestone implementation records: [1](docs/milestone-1-foundation.md), [2](docs/milestone-2-registration.md), [3](docs/milestone-3-authentication.md), [4](docs/milestone-4-admin-management.md), [5](docs/milestone-5-submissions.md), [6](docs/milestone-6-scoring-dashboard.md), [7](docs/milestone-7-frontend-integration.md), [7b](docs/milestone-7b-team-deletion.md), [7c](docs/milestone-7c-dark-mode.md), [8](docs/milestone-8-hardening.md), [9](docs/milestone-9-text-submissions.md), [9b](docs/milestone-9b-member-phone.md)
- [`docs/runbooks/deployment.md`](docs/runbooks/deployment.md) — deployment & event-day operations runbook
- [`docs/runbooks/admin-provisioning.md`](docs/runbooks/admin-provisioning.md) — admin account provisioning runbook
- [`docs/requirements/`](docs/requirements/) — product requirements and open decisions

## Current scope

Milestones 1–9 provide the full backend and two functional frontends:

- Spring Boot backend with PostgreSQL/Flyway migrations, health endpoint, CORS, security baseline, and centralized Problem Details error handling.
- Public team registration API (`POST /api/v1/registration/teams`) with 3–5 member validation (each member: full name, email, phone, optional university), unique team names and member emails, transactional inserts, and team phase-access initialization. No registration frontend ships in this repo — partner teams build against the API.
- Six-digit team codes stored as HMAC hashes with temporary AES-GCM ciphertext; asynchronous Resend dispatch to every member with retry/backoff and idempotency keys; admin code resend/regeneration.
- Admin auth (Spring Session JDBC, BCrypt, rate limiting) and participant device sessions (hashed tokens, revocable, multiple devices per team); CSRF cookie tokens on all cookie-authenticated mutations.
- Admin team/member/phase management with 3–5 limits, bulk unlock safeguards, permanent team deletion (full cascade), and audit logging; all admins have equal permissions (jury included).
- **M9 submissions:** JSON text blocks (6 PROBLEM / 4 IDEATE_BUILD / 1 PITCH, ≤ 10 000 chars each) + the five named IDEATE_BUILD links + optional labeled generic links (≤ 10) for PROBLEM/PITCH. Versioning, resubmission-only-after-permitted-rejection, immutable admin reviews, no file uploads.
- Phase scoring 20/20/60 with attribution and audit; dashboard aggregates with ETag/If-None-Match polling; admin-readable audit log API.
- Participant integration shell (code verification, backend-driven room access, text/link submission with review feedback, ~10s polling) with a documented seam for the 3D team; admin platform (ETag polling, team/member/phase management, submission review, scoring, audit viewer) with light/dark themes.
- CI: backend Testcontainers tests + frontend lint/test/build for participant and admin.

Remaining: deployment per `docs/runbooks/deployment.md` (hosting, domain, Supabase PostgreSQL, Resend domain verification, backups) and the participant 3D-world integration contract.
