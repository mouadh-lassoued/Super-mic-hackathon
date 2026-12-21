# Milestone 6 — Scoring, Dashboard, and Audit Log Access

This document records the Milestone 6 implementation of the Super Mario Hackathon backend.

## Scope

Milestone 6 adds:

- Phase score entry/update with 20/20/60 validation, evaluator attribution, and audit trail.
- Unscored representation (`scored: false`, `score: null`) and incomplete totals; total out of 100.
- Score overview for all teams (paginated).
- Admin dashboard aggregates (teams, members, phase access, submission states, scoring progress, active sessions) with ETag/If-None-Match support for polling.
- Admin-readable audit log API with filters — requested by the owner; all admins have equal access.
- Integration tests for bounds, attribution, idempotency, separation from approval/access, totals, dashboard counts, ETag 304 behavior, audit filters, authorization, and concurrent score updates.

Still out of scope: frontend integration (M7), deployment hardening (M8), the participant 3D integration contract, event closure, and score finalization/locking policy (scores remain editable; each change is attributed and audited).

## Database schema

Milestone 6 adds no Flyway migration. It maps the existing `V2__core_schema.sql` table:

- `phase_scores` (composite PK `(team_id, phase_code)`, `NUMERIC(5,2)` score with phase-specific maximum checks, `entered_by_admin_id`, `updated_by_admin_id`, timestamps)

New JPA entity `PhaseScore` with `PhaseScoreId` (mirrors the `TeamPhaseAccess` composite-key pattern). Absence of a row means **unscored**, never zero. Hibernate remains `ddl-auto: validate`.

## Scoring

Endpoints (`AdminScoreController`, `AdminScoreService`):

- `GET /api/v1/admin/teams/{teamId}/scores` — per-phase score objects plus total.
- `PUT /api/v1/admin/teams/{teamId}/phases/{phaseCode}/score` — `{ "score": 17.5 }`; returns the updated team scores.
- `GET /api/v1/admin/scores` — paginated overview ordered by lowercased team name then ID.

Behavior:

- Phase must be controllable (`REGISTER` → `400 PHASE_NOT_CONTROLLABLE`, unknown → `400 INVALID_PHASE`); maximums come from the seeded `phases` table (20/20/60).
- Validation: `score` required; at most two decimal places (`400 VALIDATION_FAILED`); `0 <= score <= phase maximum` (`400 SCORE_OUT_OF_RANGE`). The database CHECK constraints are a backstop.
- The team row is locked (`PESSIMISTIC_WRITE`) before upsert, serializing concurrent score edits.
- First entry records `enteredByAdminId`; every change records `updatedByAdminId` and timestamps. Re-entering the identical value (compared numerically, scale-insensitive) is a no-op without an audit record.
- Audit actions `SCORE_ENTERED` / `SCORE_UPDATED` store old/new `{ score, maxScore }` plus team/phase metadata in the same transaction.
- Scores are fully independent of submission approval and phase access: scoring never changes submission status or unlocks phases; reviews never change scores.
- Totals: `total.score` is `null` when nothing is scored, otherwise the sum of scored phases; `total.complete` is true only when all three controllable phases are scored; `total.maxScore` is 100.

## Dashboard

`GET /api/v1/admin/dashboard` (`AdminDashboardController`, `AdminDashboardService`) returns:

- `teams`: `totalTeams`, `totalMembers`.
- `phaseAccessUnlocked`: unlocked team counts per controllable phase.
- `submissions`: `pendingReview`, `approved`, `rejected`, `resubmissionAllowed` (rejection reviews currently permitting resubmission).
- `scores`: `fullyScoredTeams`, `averageTotal` (average total of fully scored teams, 2 decimal places, `null` when none).
- `sessions`: `activeParticipantSessions` (non-revoked, non-expired).

Aggregates use grouped count queries; score totals are computed from `phase_scores` (bounded by ~40 teams × 3 phases). ETag support uses Spring's `ShallowEtagHeaderFilter` registered only for `/api/v1/admin/dashboard` (`EtagConfig`): unchanged payloads return `304 Not Modified` for matching `If-None-Match`, enabling the confirmed ~5s polling strategy without payload transfer.

## Audit log access

`GET /api/v1/admin/audit-logs` (`AdminAuditLogController`, `AuditLogQueryService`):

- Filters: `action`, `entityType`, `entityId`, `actorAdminId`; pagination (`page`, `size` default 20, max 100); ordered newest first.
- Items: `id`, `actorAdminId`, `action`, `entityType`, `entityId`, `oldValue`, `newValue`, `metadata` (JSONB parsed into objects), `createdAt`.
- Reads use `JdbcTemplate` with bound parameters (same precedent as `AuditLogWriter`); JSONB is parsed with Jackson 3.
- All admins have equal read access per the owner's decision; no participant or public audit endpoint exists. Audit content never includes codes, tokens, passwords, or file contents.

## Tests

`backend/src/test/java/com/supermariohackathon/admin/ScoringAndDashboardIntegrationTest.java` (11 tests, Testcontainers PostgreSQL 17) covers:

- Unscored team representation and incomplete totals; unknown team `404`.
- Score entry with attribution, partial totals, and complete total (17.5 + 20 + 60 = 97.5); `SCORE_ENTERED` audit record.
- Bounds: negative, above phase maximum, cross-phase maximum misuse, three-decimal precision, missing score, `REGISTER`, unknown phase, unknown team; no rows written on rejection.
- Score update with old/new audit values, `updatedByAdminId` attribution, and idempotent re-entry (no extra audit record).
- Separation: scoring leaves submissions `PENDING_REVIEW`; approval leaves scores and phase locks untouched.
- Score overview pagination and ordering.
- Dashboard aggregates across teams, members, phase access, submission states, resubmission permissions, fully scored teams, average total, and active sessions.
- ETag polling: `200` with ETag, `304` on matching `If-None-Match`, new ETag after state changes.
- Audit log listing, action/entityType/actor filters, parsed old/new values, pagination.
- Authorization: participant cookies forbidden, unauthenticated `401`, score mutation without CSRF `403`.
- Concurrent score updates serialize under the team lock (one `SCORE_ENTERED` + one `SCORE_UPDATED`, final value is one of the two).

Existing Milestone 1–5 tests remain part of the suite unchanged.

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend tests | `cd backend && mvn test` | Passed; 60 tests run, 0 failures, 0 errors |
| Scoring/dashboard integration tests | Testcontainers PostgreSQL 17 + Flyway | 11 passed |
| Backend package | `cd backend && mvn -q package` | Passed; executable JAR built |

Frontends were not modified in Milestone 6.

## Deviations and implementation notes

- Scores remain editable after entry (the contract's enter/update semantics); there is no finalization lock. Every change is attributed and audited. If the product later requires finalization, it can be added without schema changes.
- `averageTotal` includes only fully scored teams so partial totals never masquerade as final results (FR-EVAL-05).
- ETags are weak (`ShallowEtagHeaderFilter`, MD5 of the payload) and computed per request; at ~40 teams the aggregate queries are cheap. A cached/materialized dashboard can be introduced later if needed.
- The audit read API parses JSONB in the service layer rather than mapping JSON columns in JPA, avoiding Hibernate/Jackson version coupling.

## Next milestone

Milestone 7 integrates the three frontends (registration UI, participant integration adapter for the 3D team once the contract is defined, admin dashboard UI with polling). Milestone 8 covers deployment hardening, including the cross-site cookie strategy once hosting topology is decided.
