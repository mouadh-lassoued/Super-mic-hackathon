# Super Mario Hackathon Platform

Monorepo for the Super Mario Hackathon platform: a Spring Boot REST API, three independent React frontends, and shared project documentation.

The platform supports approximately 40 teams during a 24-hour hackathon. All business rules, authentication, authorization, database access, file storage, and email delivery live in the backend. Frontends only communicate with the backend REST API.

## Monorepo structure

```text
.
├── backend/           Spring Boot REST API (Java 21, Maven, PostgreSQL, Flyway)
├── registration/      React registration platform (Vite, TypeScript)
├── participant/       React participant platform (Vite, TypeScript)
├── admin/             React admin platform (Vite, TypeScript)
├── docs/              Architecture, database, API, security, and roadmap documentation
│   └── requirements/  Product requirements and project context
├── .env.example       Environment variable reference (no real secrets)
├── compose.yaml       Local PostgreSQL for development and testing
└── README.md
```

Each frontend is independently installable, runnable, buildable, and deployable. There is no shared frontend runtime package or component library in Milestone 1.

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
- `ADMIN_EMAIL`, `ADMIN_PASSWORD` — optional bootstrap admin account. When both are set, the backend creates the admin at startup if the email does not already exist; the password is stored as a BCrypt hash. Leave blank to disable bootstrap.
- `COOKIE_SECURE` — set to `true` when serving over HTTPS so admin and participant cookies are marked `Secure`.
- `ADMIN_SESSION_TIMEOUT`, `PARTICIPANT_SESSION_COOKIE_MAX_AGE` — admin Spring Session timeout (default `12h`) and participant cookie/session lifetime (default `30d`).
- `ADMIN_LOGIN_MAX_ATTEMPTS`, `ADMIN_LOGIN_RATE_LIMIT_WINDOW`, `PARTICIPANT_VERIFY_MAX_ATTEMPTS`, `PARTICIPANT_VERIFY_RATE_LIMIT_WINDOW` — failed-attempt rate limits for admin login and participant code verification.
- `RESEND_API_KEY`, `RESEND_FROM_EMAIL`, `RESEND_BASE_URL` — Resend transactional email configuration.
- `EMAIL_AUTO_DISPATCH`, `EMAIL_SCHEDULER_ENABLED`, `EMAIL_DISPATCH_INTERVAL_MS`, `EMAIL_MAX_ATTEMPTS`, `EMAIL_RETRY_BASE_DELAY_SECONDS` — email dispatch and retry behavior.
- `STORAGE_PROVIDER` — submission file storage: `local` (default, filesystem for development/tests) or `supabase` (private bucket).
- `STORAGE_LOCAL_ROOT_DIR` — local storage root (default `data/uploads`).
- `STORAGE_MAX_FILE_SIZE`, `STORAGE_MAX_REQUEST_SIZE` — upload size limits (defaults `20MB` / `21MB`).
- `SUPABASE_PROJECT_URL`, `SUPABASE_SERVICE_ROLE_KEY`, `SUPABASE_STORAGE_BUCKET`, `SUPABASE_STORAGE_SIGNED_URL_TTL_SECONDS` — backend-only Supabase Storage integration, required when `STORAGE_PROVIDER=supabase`.

Frontend environment variables:

- Each app reads `VITE_API_BASE_URL` from its own `.env` file (see each app's `.env.example`).
- Only the public backend base URL belongs in frontend environment files. Never put database credentials, Supabase service-role keys, or Resend API keys in frontend code or `VITE_*` variables.

## Local development

### 1. Start local PostgreSQL

```bash
docker compose up -d postgres
docker compose ps
```

Stop it with `docker compose down`. Use `docker compose down -v` to remove the local data volume. Local PostgreSQL is only for development and testing; production uses Supabase-hosted PostgreSQL.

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

Registration (port `5173`):

```bash
cd registration
cp .env.example .env
npm install
npm run dev
```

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

The backend tests use Testcontainers and require Docker. They start PostgreSQL 17, run Flyway, verify that the Spring application context starts, and cover registration validation, duplicate handling, transaction rollback, concurrency, mocked Resend email dispatch/retry behavior, admin login/logout and JDBC sessions, participant code verification and hashed device sessions, multiple devices, session revocation, CSRF, rate limiting, admin bootstrap, admin/participant authorization boundaries, admin team/member management with 3–5 limits and concurrent edits, phase access and bulk unlock safeguards, audit records, phase submissions with file validation and versioning, resubmission rules, admin review workflow and immutability, download authorization, concurrent submissions, score bounds/attribution/audit, dashboard aggregates and ETag polling, and audit log access.

Frontend checks (run independently per app):

```bash
cd registration   # or participant, admin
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
| `registration/` | `npm run dev` | Start registration frontend on port 5173 |
| `registration/` | `npm run build` | Type-check and build registration frontend |
| `participant/` | `npm run dev` | Start participant frontend on port 5174 |
| `participant/` | `npm run build` | Type-check and build participant frontend |
| `admin/` | `npm run dev` | Start admin frontend on port 5175 |
| `admin/` | `npm run build` | Type-check and build admin frontend |
| Any frontend | `npm run lint` | Run oxlint |
| Any frontend | `npm run test` | Run vitest component/unit tests |
| Any frontend | `npm run preview` | Preview the production build |

## Documentation

- [`docs/architecture.md`](docs/architecture.md) — architecture and integration boundaries
- [`docs/database.md`](docs/database.md) — proposed PostgreSQL schema and ER diagram
- [`docs/api-contract.md`](docs/api-contract.md) — planned REST API contract
- [`docs/security.md`](docs/security.md) — authentication, authorization, and security design
- [`docs/roadmap.md`](docs/roadmap.md) — implementation milestones and test strategy
- [`docs/milestone-1-foundation.md`](docs/milestone-1-foundation.md) — Milestone 1 implementation record
- [`docs/milestone-2-registration.md`](docs/milestone-2-registration.md) — Milestone 2 implementation record
- [`docs/milestone-3-authentication.md`](docs/milestone-3-authentication.md) — Milestone 3 implementation record
- [`docs/milestone-4-admin-management.md`](docs/milestone-4-admin-management.md) — Milestone 4 implementation record
- [`docs/milestone-5-submissions.md`](docs/milestone-5-submissions.md) — Milestone 5 implementation record
- [`docs/milestone-6-scoring-dashboard.md`](docs/milestone-6-scoring-dashboard.md) — Milestone 6 implementation record
- [`docs/milestone-7-frontend-integration.md`](docs/milestone-7-frontend-integration.md) — Milestone 7 implementation record
- [`docs/milestone-7b-team-deletion.md`](docs/milestone-7b-team-deletion.md) — Milestone 7b implementation record (admin team deletion)
- [`docs/milestone-7c-dark-mode.md`](docs/milestone-7c-dark-mode.md) — Milestone 7c implementation record (dark mode)
- [`docs/milestone-8-hardening.md`](docs/milestone-8-hardening.md) — Milestone 8 implementation record (hardening)
- [`docs/runbooks/deployment.md`](docs/runbooks/deployment.md) — deployment & event-day operations runbook
- [`docs/runbooks/admin-provisioning.md`](docs/runbooks/admin-provisioning.md) — admin account provisioning runbook
- [`docs/requirements/`](docs/requirements/) — product requirements and open decisions

## Current scope

Milestones 1–7 provide the full backend plus the three functional frontends:

- Spring Boot backend with PostgreSQL/Flyway migrations for the full core domain schema, health endpoint, CORS, security baseline, and centralized error handling.
- Public team registration (`POST /api/v1/registration/teams`) with 3–5 member validation, unique team names and member emails, transactional inserts, and team phase-access initialization.
- Shared six-digit team code generation stored as an HMAC hash, with temporary AES-GCM ciphertext for email delivery.
- Asynchronous Resend email dispatch to every member with retry/backoff, failure tracking, and ciphertext clearing once all deliveries succeed.
- Admin login/logout/me backed by Spring Security and Spring Session JDBC, BCrypt password hashing, optional environment-based admin bootstrap, CSRF cookie tokens, and rate limiting.
- Participant six-digit code verification issuing independent, revocable, device-scoped `HttpOnly` cookie sessions; only SHA-256 token hashes are stored in `participant_sessions`.
- Multiple simultaneous participant sessions per team, participant logout, admin session listing/revocation scoped by team, and authorization boundary tests.
- Admin team list/search/detail/rename, permanent team deletion (full cascade incl. submissions and stored files, confirmation dialog, `TEAM_DELETED` audit snapshot), member add/edit/remove with 3–5 enforcement, row-locked concurrent edits, and audit logging.
- Admin team-code resend/regeneration (retries incomplete deliveries; generates a new code once fully delivered, invalidating the old one) with confirmation and audit; per-delivery Resend idempotency keys.
- Rate limiting on admin login, participant verification, and registration, with proxy-aware client-IP resolution; CI pipeline for backend tests and frontend lint/test/build.
- Admin phase metadata, per-team phase lock/unlock with arbitrary unlock order, immutable `REGISTER`, and bulk unlock for selected or all teams with expected-count validation and atomic audit records.
- Participant phase submissions (multipart PDF upload; Phase 2 adds five named links) with phase-lock enforcement, versioning, resubmission-only-after-permitted-rejection rules, and backend file validation (extension, content type, magic bytes, size).
- Storage adapter with local-filesystem implementation (default for development/tests) and Supabase Storage implementation activated by environment configuration; authorized downloads via provider-signed URLs or one-time local token URLs.
- Admin submission listing/filtering, detail with full version/review history, approve/reject with rejection notes and explicit resubmission permission, and audit records; participant state includes latest submission status and review feedback.
- Phase scoring with 20/20/60 validation, evaluator attribution, `SCORE_ENTERED`/`SCORE_UPDATED` audit records, unscored representation, and totals out of 100 marked incomplete until all phases are scored; scores are independent of approval and phase access.
- Admin dashboard aggregates (teams, members, phase access, submission states, scoring progress, active sessions) with ETag/If-None-Match support for polling, plus an admin-readable audit log API with filters.
- Three functional React/TypeScript frontends with light/dark themes (persisted toggle, system-preference default): registration form with 3–5 member validation and success/error states; participant integration shell (code verification, backend-driven room access, submissions with review feedback, ~10s polling) with a documented seam for the 3D team; admin dashboard (ETag polling, team/member/phase management, team deletion with confirmation, bulk unlock confirmation, session revocation, submission review, scoring, audit log viewer).
- Local PostgreSQL Compose service and project documentation.

Deployment hardening (M8) is not implemented yet, and the participant 3D-world integration contract is still to be defined. Pitch Deck format (currently PDF-only) and the 20 MB upload cap are documented, reversible assumptions pending product confirmation; participant session lifetime defaults, code regeneration/resend policy, file retention, and score finalization policy remain configurable or pending.
