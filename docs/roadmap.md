# Implementation Roadmap

Each milestone is independently testable. Do not claim completion without running the relevant checks.

## M1 — Project foundation (complete)

Deliverables:

- Monorepo with `backend/`, `registration/`, `participant/`, `admin/`, `docs/`.
- Spring Boot 4.2.1 / Java 21 backend skeleton with WebMVC, JPA, Validation, Security, Actuator, Flyway, PostgreSQL driver.
- Health endpoint, environment-based datasource configuration, CORS for the three frontend origins, centralized Problem Details error handling, deny-by-default security baseline.
- Flyway baseline migration; JPA `ddl-auto: validate`.
- Three independent Vite/React/TypeScript apps with configurable API base URLs and minimal homepages.
- Root `.env.example`, `.gitignore`, `compose.yaml` (PostgreSQL only), README and docs.

Test strategy:

- Backend context test with Testcontainers PostgreSQL and Flyway.
- Backend compile/package.
- Each frontend lint and production build.
- `docker compose config` validation.

## M2 — Core schema and team registration (complete)

Deliverables:

- Flyway migrations for phases, teams, members, admins, sessions, phase access, submissions, files, links, reviews, scores, audit logs.
- Public team registration endpoint, 3–5 member validation, transactional insert.
- Shared six-digit code generation with keyed hash; Resend integration to every member.
- Email failure/retry behavior implemented only after product confirmation.

Tests: validation rules, transaction rollback, duplicate handling per decision, code not leaked, Resend mocked, concurrency, migration on Testcontainers.

## M3 — Authentication (complete)

Deliverables:

- Admin login/session/logout with CSRF and rate limiting.
- Participant code verification with rate limiting and persistent device-scoped cookie sessions.
- Multiple simultaneous sessions per team; session revocation support.
- Authorization boundary tests.

Tests: invalid code, rate limit, multiple devices, session persistence, CSRF, admin-only access, no team-ID trust.

Implementation record: [Milestone 3 — Authentication and sessions](milestone-3-authentication.md).

## M4 — Admin team and phase management (complete)

Deliverables:

- Team list/search/detail/edit; member add/edit/remove with 3–5 enforcement.
- Individual lock/unlock and bulk unlock with expected-count safeguard.
- Arbitrary unlock order; `REGISTER` immutable.
- Audit logging for all sensitive changes.

Tests: concurrent member edits, min/max limits, bulk count mismatch, phase independence, audit records.

Implementation record: [Milestone 4 — Admin team and phase management](milestone-4-admin-management.md).

## M5 — Submissions, storage, and review

Deliverables:

- Phase 1 PDF, Phase 2 PDF + five named links, Phase 3 Pitch Deck (format/size pending confirmation).
- Private Supabase Storage integration, backend-proxied upload validation, authorized signed downloads.
- Submission versioning and resubmission rules.
- Admin review workflow, rejection notes, resubmission permission, version history.

Tests: phase lock enforcement, file size/MIME/content validation, IDOR, resubmission rules, version preservation, review immutability, audit logging, storage adapter with local/test double.

## M6 — Scoring and dashboard

Deliverables:

- Score entry with 20/20/60 validation, evaluator attribution, audit trail.
- Unscored representation and incomplete totals.
- Admin dashboard aggregates with ETag polling.

Tests: score bounds, separation from approval, totals, dashboard counts, audit records.

## M7 — Frontend integration

Deliverables:

- Registration UI, participant integration adapter for the 3D team, admin dashboard UI.
- Loading/error/success states and phase visibility based on backend state.

Tests: component tests where valuable and end-to-end journeys across the three apps.

## M8 — Hardening and deployment

Deliverables:

- Production secrets, HTTPS, CORS, backups, rate-limit tuning, private storage verification, operational docs.
- Deployment target configuration once confirmed.

Tests: authorization/rate-limit checks, concurrency, storage privacy, smoke tests.
