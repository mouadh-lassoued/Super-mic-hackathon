# Milestone 4 — Admin Team and Phase Management

This document records the Milestone 4 implementation of the Super Mario Hackathon backend.

## Scope

Milestone 4 adds:

- Paginated, searchable admin team listing with member counts, phase access, and active participant-session counts.
- Team detail and team rename.
- Member add, edit, and remove with 3–5 member enforcement and row-locked concurrency safety.
- Phase metadata and per-team phase-access listing.
- Individual phase lock/unlock with arbitrary unlock order and immutable `REGISTER`.
- Bulk unlock for selected teams or all teams with an expected-affected-count safeguard.
- Audit logging for team, member, and phase-access changes in the same transaction as each mutation.
- Integration tests for authorization, CSRF, limits, concurrency, phase independence, bulk atomicity, and audit records.

Still out of scope: submissions, reviews, scoring, Supabase Storage, admin dashboard features, frontend integration, team-code resend/regeneration for member changes, and submission progress in the team list.

## Key implementation decisions

### Team and member management

- `AdminTeamService` lists teams ordered by lowercased name then ID. `q` is trimmed and matched case-insensitively as a substring against team name, member full name, or member email.
- Team list responses contain `id`, `name`, `memberCount`, a `phases` map for `PROBLEM`/`IDEATE_BUILD`/`PITCH`, `activeParticipantSessionCount`, `createdAt`, and `updatedAt`.
- Team detail returns the full member list and phase-access objects. Missing phase-access rows are represented as locked.
- Only the team name is editable at team level. Renames trim the name and preserve case-insensitive uniqueness; renaming to the same name is a no-op without an audit record.
- Member requests accept `fullName`, `email`, and optional `university`. Names are trimmed, emails are lowercased, and blank universities become `null`.
- Member add and remove lock the team row with `PESSIMISTIC_WRITE` before checking the current count, so concurrent edits cannot violate the 3–5 limit. Email uniqueness is also enforced by the database unique index.
- Adding a member at 5 returns `409 TEAM_MEMBER_LIMIT_REACHED`; removing a member at 3 returns `409 TEAM_MEMBER_MINIMUM_REQUIRED`. No minimum-member exception flow is implemented.
- Added or edited members do not automatically receive the team verification code; resend/regeneration policy remains open.

### Phase access

- `GET /api/v1/admin/phases` reads the seeded `phases` table in `sort_order` and includes `REGISTER` metadata. `REGISTER` is not controllable.
- Team-facing phase operations cover only `PROBLEM`, `IDEATE_BUILD`, and `PITCH`. Unknown codes return `400 INVALID_PHASE`; attempts to control `REGISTER` return `400 PHASE_NOT_CONTROLLABLE`.
- Individual updates are idempotent for the same state and write no audit record when nothing changes. A real transition records `PHASE_UNLOCKED` or `PHASE_LOCKED` with before/after phase snapshots.
- Bulk unlock accepts exactly one scope: `allTeams=true` or a non-empty `teamIds` list. Supplying both, or neither, returns `400 BULK_SCOPE_INVALID`. Duplicate team IDs are deduplicated; unknown team IDs return `404 TEAM_NOT_FOUND`.
- Target team rows are locked in ID order before phase-access rows are read. Missing phase-access rows are treated as locked and can be created during bulk unlock.
- `expectedAffectedCount` counts only teams transitioning from locked to unlocked. Already-unlocked teams are excluded. A mismatch returns `409 BULK_COUNT_MISMATCH` with `currentAffectedCount` and `phaseCode`; no phase or audit changes are committed.
- Successful bulk unlock writes one `PHASE_BULK_UNLOCKED` summary audit record and one `PHASE_UNLOCKED` record per affected team. A zero-affected bulk request writes no bulk audit record.

### Audit logging

- `AuditLogWriter` inserts into `audit_logs` through `JdbcTemplate` in the caller's transaction, serializing old/new values and metadata to JSONB with Jackson 3 (`tools.jackson.databind.ObjectMapper`).
- Audit actions implemented: `TEAM_UPDATED`, `MEMBER_ADDED`, `MEMBER_UPDATED`, `MEMBER_REMOVED`, `PHASE_UNLOCKED`, `PHASE_LOCKED`, and `PHASE_BULK_UNLOCKED`.
- Audit records store actor, action, entity type/ID, old/new values, and metadata such as team ID, phase code, bulk flag, scope, and affected counts. They never store verification codes, session tokens, or passwords.

### Errors

- `ApiException` now supports extra Problem Details properties, used for `currentAffectedCount` and `phaseCode` on bulk mismatches.
- `GlobalExceptionHandler` maps type-mismatch request errors to `400 VALIDATION_FAILED`.
- Admin management error codes: `TEAM_NOT_FOUND`, `MEMBER_NOT_FOUND`, `TEAM_NAME_TAKEN`, `EMAIL_ALREADY_REGISTERED`, `TEAM_MEMBER_LIMIT_REACHED`, `TEAM_MEMBER_MINIMUM_REQUIRED`, `INVALID_PHASE`, `PHASE_NOT_CONTROLLABLE`, `BULK_SCOPE_INVALID`, and `BULK_COUNT_MISMATCH`.

## Database schema

Milestone 4 adds no Flyway migration. It uses existing tables from `V2__core_schema.sql`:

- `phases`
- `teams`
- `team_members`
- `team_phase_access`
- `participant_sessions`
- `audit_logs`

Flyway remains the schema owner and Hibernate runs with `ddl-auto: validate`.

## Configuration

No new environment variables were added in Milestone 4. Admin endpoints continue to use the existing `ADMIN_SESSION`, CSRF, CORS, and `ROLE_ADMIN` configuration from Milestone 3.

## Tests

`backend/src/test/java/com/supermariohackathon/admin/AdminManagementIntegrationTest.java` covers:

- Team list pagination, search by team/member, phase access, and active participant-session counts.
- Team detail and unknown-team handling.
- Team rename, uniqueness conflict, and audit old/new values.
- Member add/edit/remove, 3–5 limits, duplicate emails, validation, and audit records.
- Concurrent member additions and removals respecting the maximum and minimum.
- Unauthenticated, participant, and missing-CSRF access to team/phase mutations.
- Phase metadata and per-team phase-access listing.
- Independent phase unlock/lock, arbitrary order, `REGISTER` immutability, and audit records.
- Bulk unlock selected teams counting only newly unlocked teams, plus per-team and summary audit records.
- Bulk unlock all teams with scope validation and zero-team handling.
- Atomic bulk count mismatch with no phase or audit changes.

Existing Milestone 2 and Milestone 3 tests remain part of the suite.

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend package and tests | `cd backend && mvn -q package` | Passed; 35 tests run, 0 failures, 0 errors |
| Admin management integration tests | Testcontainers PostgreSQL 17 + Flyway | 13 passed |
| Auth integration tests | Testcontainers PostgreSQL 17 + Flyway | 11 passed |
| Registration integration tests | Testcontainers PostgreSQL 17 + Flyway | 9 passed |
| Context and health tests | Testcontainers PostgreSQL 17 + Flyway | 2 passed |
| Compose validation | `docker compose config` | Passed |

Frontends were not modified in Milestone 4.

## Deviations and implementation notes

- `Phase.maxScore` is mapped as `Short` and `sortOrder` as `short` to match the PostgreSQL `SMALLINT` columns under `ddl-auto: validate`; the API converts `maxScore` to `Integer`.
- Team summaries expose only the three controllable phases in their `phases` map, while team detail exposes the three phase-access objects and `GET /api/v1/admin/phases` includes `REGISTER`.
- Active participant-session counts use non-revoked sessions whose `expires_at` is null or in the future.
- Submission progress is not included in team list/detail responses because submissions are not implemented until Milestone 5.
- Member changes do not send or regenerate team verification codes; the resend/regeneration policy remains pending product confirmation.
