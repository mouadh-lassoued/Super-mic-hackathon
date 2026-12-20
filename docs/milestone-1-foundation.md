# Milestone 1 — Project Foundation

This document records the Milestone 1 implementation of the Super Mario Hackathon monorepo.

## Scope

Milestone 1 establishes a clean, independently buildable foundation:

- Spring Boot REST API skeleton.
- Three independent React/TypeScript frontends.
- Local PostgreSQL development service.
- Environment configuration reference and secret-handling rules.
- Project documentation and implementation roadmap.

The following are intentionally not implemented yet: database business entities, team registration, participant/admin authentication, phase access, submissions, reviews, scoring, Supabase Storage integration, Resend integration, and admin dashboard features.

## Repository layout

```text
.
├── backend/              Spring Boot REST API
├── registration/         Registration frontend
├── participant/          Participant frontend
├── admin/                Admin frontend
├── docs/                 Project documentation
│   └── requirements/     Original product requirements
├── .env.example          Environment variable reference
├── .gitignore
├── compose.yaml          Local PostgreSQL service
└── README.md
```

## Technology versions

| Area | Selection |
|---|---|
| Backend language | Java 21 target (`--release 21`) |
| Backend framework | Spring Boot 4.2.1 |
| Build tool | Maven 3.10 |
| Persistence | Spring Data JPA, Hibernate ORM 7.4.18 |
| Database | PostgreSQL 17 locally; Supabase-hosted PostgreSQL in production |
| Migrations | Flyway 12.11.0 |
| Security | Spring Security (deny-by-default baseline) |
| Frontends | React 19.3.1, Vite 8.4.4, TypeScript 7.0.2 |
| Frontend linting | oxlint 1.98.0 |
| Package manager | npm (one lockfile per frontend) |

## Backend foundation

Key files:

- `backend/pom.xml` — dependencies and Java 21 build configuration.
- `backend/src/main/java/com/supermariohackathon/SuperMarioHackathonApplication.java` — application entry point.
- `backend/src/main/java/com/supermariohackathon/config/CorsProperties.java` — typed CORS configuration.
- `backend/src/main/java/com/supermariohackathon/security/SecurityConfig.java` — security filter chain, CORS, CSRF baseline, public health access.
- `backend/src/main/java/com/supermariohackathon/controller/HealthController.java` — `GET /api/v1/health`.
- `backend/src/main/java/com/supermariohackathon/dto/HealthResponse.java` — health response DTO.
- `backend/src/main/java/com/supermariohackathon/exception/GlobalExceptionHandler.java` — centralized RFC 9457 Problem Details responses.
- `backend/src/main/resources/application.yml` — environment-based datasource, Flyway, JPA, Actuator, and CORS configuration.
- `backend/src/main/resources/db/migration/V1__baseline.sql` — Flyway baseline with no business tables.
- `backend/src/test/java/com/supermariohackathon/SuperMarioHackathonApplicationTests.java` — Testcontainers context test and public health endpoint test.

Package placeholders for `entity`, `repository`, and `service` establish the intended separation of concerns without introducing business logic.

Security baseline:

- Health endpoints are public.
- All other requests are denied until authentication and authorization are implemented.
- CORS allows only the configured frontend origins.
- JPA schema generation is disabled in favor of Flyway (`ddl-auto: validate`).
- Spring Boot's generated-password user auto-configuration is excluded until real admin authentication exists.

## Frontend foundation

Each frontend is independent and contains its own:

- `package.json` and `package-lock.json`
- `vite.config.ts`
- TypeScript configuration
- oxlint configuration
- `.env.example`
- `src/config/env.ts`
- Minimal placeholder homepage

Development ports:

| Application | Dev port | Preview port |
|---|---:|---:|
| Registration | 5173 | 4173 |
| Participant | 5174 | 4174 |
| Admin | 5175 | 4175 |

All frontends read the backend URL from `VITE_API_BASE_URL`. Only public backend URLs belong in frontend environment files.

## Local development

Start PostgreSQL:

```bash
docker compose up -d postgres
```

Start the backend:

```bash
cd backend
mvn spring-boot:run
```

Start a frontend, for example registration:

```bash
cd registration
cp .env.example .env
npm install
npm run dev
```

Repeat for `participant/` and `admin/`.

The backend does not automatically load the root `.env`. Local defaults in `application.yml` match `compose.yaml`; for explicit configuration, export variables into the shell before starting the backend.

## Environment variables

Root `.env.example` documents placeholders for:

- Local PostgreSQL (`POSTGRES_*`)
- Backend database connection (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`)
- Backend server and CORS (`SERVER_PORT`, `CORS_ALLOWED_ORIGINS`)
- Supabase project, storage bucket, and service-role credentials
- Production Supabase database credentials
- Resend API key and sender address
- Frontend API base URLs

`.env` files are ignored by Git. Supabase service-role keys, database credentials, and Resend keys must never be exposed to frontend applications.

## Verification results

The following commands were run successfully after implementation:

| Check | Command | Result |
|---|---|---|
| Backend package and tests | `cd backend && mvn -q package` | Passed; 2 tests run, 0 failures |
| Backend context + health test | Testcontainers PostgreSQL 17 + Flyway | Passed |
| Registration lint/build | `cd registration && npm run lint && npm run build` | Passed |
| Participant lint/build | `cd participant && npm run lint && npm run build` | Passed |
| Admin lint/build | `cd admin && npm run lint && npm run build` | Passed |
| Compose validation | `docker compose config` | Passed |

The backend test requires Docker because it starts a Testcontainers PostgreSQL instance.

## Deviations and implementation notes

- `spring-boot-starter-webmvc` is used instead of the deprecated `spring-boot-starter-web` starter in Spring Boot 4.
- The current repository root is the monorepo root; no nested `super-mario-hackathon/` directory was created.
- Existing requirements were moved from `super-mario-hackathon-agent-docs/` to `docs/requirements/`.
- Frontend API configuration falls back to `http://localhost:8080` in one config module when `VITE_API_BASE_URL` is absent.

## Next milestone

Milestone 2 introduces the core database schema and team registration workflow. Before implementation, the open product decisions affecting registration and email delivery must be confirmed, including team-level registration fields and Resend failure/retry behavior.
