# Implementation Roadmap

Each milestone is independently testable. Do not claim completion without running the relevant checks.

## M1 — Project foundation (complete)

Deliverables:

- Monorepo with `backend/`, `participant/`, `admin/`, `docs/` (the experimental `registration/` frontend was removed 2026-12-22; the registration API remains).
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

## M5 — Submissions, storage, and review (complete; submission format superseded by M9)

Deliverables:

- Phase 1 PDF, Phase 2 PDF + five named links, Phase 3 Pitch Deck (PDF-only and 20 MB default are documented, reversible assumptions pending product confirmation).
- Storage adapter with local-filesystem implementation (default for development/tests) and Supabase Storage implementation activated by environment configuration; backend-proxied upload validation, authorized downloads (provider-signed URLs or one-time local token URLs).
- Submission versioning and resubmission rules.
- Admin review workflow, rejection notes, resubmission permission, version history.
- Participant `/me` and verify responses include latest submission state and review feedback per phase.

Tests: phase lock enforcement, file size/MIME/content validation, IDOR, resubmission rules, version preservation, review immutability, audit logging, concurrent submissions, CSRF, download authorization.

Implementation record: [Milestone 5 — Submissions, storage, and review](milestone-5-submissions.md).

## M6 — Scoring and dashboard (complete)

Deliverables:

- Score entry with 20/20/60 validation, evaluator attribution, audit trail (`SCORE_ENTERED`/`SCORE_UPDATED`).
- Unscored representation and incomplete totals; score overview for all teams.
- Admin dashboard aggregates with ETag/If-None-Match polling support.
- Admin-readable audit log API with filters (owner request; all admins have equal access).

Tests: score bounds, separation from approval, totals, dashboard counts, ETag 304 behavior, audit records and filters, concurrent score updates.

Implementation record: [Milestone 6 — Scoring, dashboard, and audit log access](milestone-6-scoring-dashboard.md).

## M7 — Frontend integration (complete)

Deliverables:

- Registration UI, participant integration shell + documented adapter seam for the 3D team (contract still to be defined by the owner), admin dashboard UI.
- Loading/error/success states and phase visibility based on backend state; dashboard ETag polling (~5s) and participant state polling (~10s + focus).
- Bulk unlock confirmation dialog with phase + affected locked-team count and mismatch recovery.

Tests: vitest + Testing Library component/unit tests per app (37 total) and manual end-to-end journeys across the three apps.

Implementation record: [Milestone 7 — Frontend integration](milestone-7-frontend-integration.md).

## M8 — Hardening and deployment (hardening complete; deployment pending hosting)

Deliverables completed:

- Proxy-aware client-IP resolution for rate limiting (`forward-headers-strategy`), registration rate limiting, Resend idempotency keys.
- Admin code resend/regeneration (backend endpoint + admin UI with confirmation), `CODE_RESENT`/`CODE_REGENERATED` audit.
- CI pipeline (backend Testcontainers tests + frontend lint/test/build ×3).
- Admin provisioning runbook + seed for the 5 organizer accounts; deployment/event-day runbook (Option A: one parent domain, single backend instance).

Pending (owner actions): hosting targets and domain, Supabase project provisioning (PostgreSQL only — Storage removed in M9), Resend sending-domain verification, production secrets, backups + restore drill, post-deploy smoke tests.

Tests: rate-limit checks (registration), resend/requeue/regeneration semantics, authorization/CSRF, old-code invalidation.

Implementation record: [Milestone 8 — Hardening](milestone-8-hardening.md). Runbooks: [deployment](runbooks/deployment.md), [admin provisioning](runbooks/admin-provisioning.md).

## M9 — Text + link submissions (complete; breaking contract change before launch)

Owner decision 2026-12-22: no more PDF uploads — submissions are structured text blocks plus links. Applied in place to the v1 contract before any team shipped against it; the team-facing API reference PDF is regenerated.

Deliverables:

- JSON `POST /api/v1/participant/phases/{phaseCode}/submissions` with `texts` (6 required blocks for PROBLEM, 4 for IDEATE_BUILD, 1 for PITCH; ≤ 10 000 chars each), the unchanged five named `links` for IDEATE_BUILD, and optional labeled `genericLinks` (≤ 10) for PROBLEM/PITCH.
- `submission_texts` + `submission_generic_links` tables (V4 migration); `submission_files` dropped.
- File-storage layer removed entirely (local/Supabase adapters, download-url endpoint, `/api/v1/files/local/{token}`, `STORAGE_*`/`SUPABASE_STORAGE_*` config); Supabase is PostgreSQL-only.
- Admin submission detail renders text blocks + links; participant shell submits text blocks with the French requirement questions as labels.
- Versioning, resubmission gating, review workflow, scoring, audit, CSRF, and rate limiting unchanged.
- Experimental registration frontend removed (owner decision 2026-12-22); the public registration API and its rate limiting remain for partner teams. CI frontend matrix is now participant + admin.

Tests: 72 backend (Testcontainers) + 22 admin + 19 participant, all passing; both frontend builds typecheck.

Implementation record: [Milestone 9 — Text + link submissions](milestone-9-text-submissions.md).

## M9b — Member phone numbers (complete)

Owner request 2026-12-24: members carry a full name, email, university, and phone number. `phone` is required (owner decision 2026-12-25, ≤ 30 characters) and `university` stays optional. This is a coordinated breaking change for registration clients.

Deliverables: `V5__member_phone.sql`, phone in registration and admin member add/edit/detail, audit snapshots, and the admin member table and forms.

Tests: 78 backend (Testcontainers) + 25 admin, all passing.

Implementation record: [Milestone 9b — Member phone numbers](milestone-9b-member-phone.md).
