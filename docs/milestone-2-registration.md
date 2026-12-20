# Milestone 2 — Core Schema, Team Registration, and Email Delivery

This document records the Milestone 2 implementation of the Super Mario Hackathon backend.

## Scope

Milestone 2 adds:

- Flyway migration for the full core domain schema.
- Public team registration with 3–5 member validation and transactional inserts.
- Unique team names and member emails (case-insensitive).
- Shared six-digit team code generation with keyed HMAC storage and temporary AES-256-GCM ciphertext.
- Resend email delivery to every registered member, dispatched asynchronously after commit.
- Persistent email delivery rows with retry/backoff, terminal failure tracking, and ciphertext clearing once all deliveries succeed.
- Integration tests covering validation, duplicates, rollback, concurrency, code secrecy, and mocked email dispatch/retry.

Still out of scope: participant/admin authentication, admin team and phase management, submissions, reviews, scoring, Supabase Storage, registration frontend integration, and rate limiting.

## Confirmed product decisions

- Team-level registration field: `name` only (required, max 120 characters).
- Team names are unique case-insensitively.
- Member emails are unique case-insensitively across all teams and within a team request.
- Registration commits even if email delivery fails; delivery is retried asynchronously.
- The team verification code ciphertext is retained while any delivery for the current code generation is pending, retryable, or failed, and cleared when all deliveries for that generation are `SENT`.
- The plaintext code is never returned by the API, logged, or placed in a URL.

## Database schema

Migration: `backend/src/main/resources/db/migration/V2__core_schema.sql`

Tables created:

- `phases` (seeded with `REGISTER`, `PROBLEM`, `IDEATE_BUILD`, `PITCH`)
- `teams`
- `team_members`
- `admins`
- `participant_sessions`
- `team_phase_access`
- `submissions`
- `submission_files`
- `submission_links`
- `submission_reviews`
- `phase_scores`
- `audit_logs`
- `email_deliveries`

Important constraints and indexes:

- `ux_teams_name_lower` — unique team names case-insensitively.
- `ux_team_members_email_lower` — unique member emails case-insensitively.
- `teams.verification_code_hash` unique and `VARCHAR(64)` to match JPA validation.
- `email_deliveries` uniqueness on `(team_id, team_member_id, purpose, code_generation)` and due-query index on `(status, next_attempt_at)`.
- `team_phase_access` rows are created for the three controllable phases (`PROBLEM`, `IDEATE_BUILD`, `PITCH`) and start locked.
- `REGISTER` is not represented as a lockable row; it is always open.

## Registration flow

Endpoint: `POST /api/v1/registration/teams` (`RegistrationController`)

Request:

```json
{
  "name": "Team Mushroom",
  "members": [
    { "fullName": "Mario Rossi", "email": "mario@example.com", "university": "Uni" },
    { "fullName": "Luigi Bianchi", "email": "luigi@example.com" },
    { "fullName": "Peach Moreau", "email": "peach@example.com", "university": "Uni" }
  ]
}
```

Behavior (`RegistrationService`):

1. Validate 3–5 members and member fields using Jakarta Validation.
2. Trim team name; reject case-insensitive duplicate names with `409 TEAM_NAME_TAKEN`.
3. Normalize member emails to lowercase; reject duplicates within the request or existing database rows with `409 EMAIL_ALREADY_REGISTERED`.
4. Generate a six-digit code, ensuring the HMAC hash is unique.
5. Store team with HMAC-SHA256 hash and AES-256-GCM ciphertext.
6. Insert members, phase-access rows, and one `PENDING` email delivery per member.
7. Publish `TeamRegisteredEvent` and return `201` with `teamId`, `memberCount`, and a confirmation message.

Transaction and concurrency handling:

- The entire registration is transactional.
- Unique constraint violations during team/member flushes are translated to the appropriate `409` API errors.
- Concurrent registrations sharing an email allow only one team to commit; the failed transaction rolls back its team, members, access rows, and delivery rows.

## Verification code protection

`TeamCodeCrypto` uses:

- `TEAM_CODE_PEPPER` — keyed HMAC-SHA256 for `teams.verification_code_hash`.
- `TEAM_CODE_ENCRYPTION_KEY` — Base64-encoded 32-byte AES-256-GCM key for `teams.verification_code_ciphertext`.

The encryption key is development-only in `.env.example` and must be replaced in shared/production environments. Missing or invalid configuration fails startup.

## Email delivery

Components in `backend/src/main/java/com/supermariohackathon/email/`:

- `ResendEmailClient` — calls `POST /emails` on the configured Resend base URL with `Authorization: Bearer <RESEND_API_KEY>`. Retryable failures: HTTP 429, HTTP 5xx, network errors. Non-retryable failures: other HTTP 4xx, missing API key/sender, missing message id.
- `EmailTemplateRenderer` — HTML and plain-text French team-code email; escapes team name/code in HTML.
- `EmailDispatchService` — locks due `PENDING` deliveries (`PESSIMISTIC_WRITE`), decrypts the current team code, sends one email per member, marks `SENT` with provider message id, or schedules retry/failure. Clears team ciphertext when no non-`SENT` deliveries remain for the current code generation.
- `EmailDispatchScheduler` — periodic sweep of due deliveries (disabled when `EMAIL_SCHEDULER_ENABLED=false`).
- `TeamRegistrationEmailListener` — `@Async` + `@TransactionalEventListener(AFTER_COMMIT)` immediate dispatch for a newly registered team (disabled when `EMAIL_AUTO_DISPATCH=false`).

Retry behavior:

- `EMAIL_MAX_ATTEMPTS` (default `5`).
- Exponential backoff from `EMAIL_RETRY_BASE_DELAY_SECONDS` (default `30`), capped at one hour.
- Retryable failures keep status `PENDING` with `next_attempt_at` in the future until max attempts, then `FAILED`.
- Non-retryable failures become `FAILED` immediately.
- `last_error` stores a bounded error message; the verification code is never included.

Email configuration in `backend/src/main/resources/application.yml`:

- `RESEND_API_KEY`, `RESEND_FROM_EMAIL`, `RESEND_BASE_URL`
- `EMAIL_AUTO_DISPATCH`, `EMAIL_SCHEDULER_ENABLED`, `EMAIL_DISPATCH_INTERVAL_MS`, `EMAIL_MAX_ATTEMPTS`, `EMAIL_RETRY_BASE_DELAY_SECONDS`

## Security configuration

- `POST /api/v1/registration/teams` is public.
- CSRF is ignored only for `/api/v1/registration/**`.
- All other non-health endpoints remain denied until later milestones add authentication and authorization.
- Health endpoints remain public.
- CORS remains restricted to configured origins.

## Tests

`backend/src/test/java/com/supermariohackathon/registration/RegistrationIntegrationTest.java` covers:

- Successful registration: normalized name/emails, member and phase-access rows, pending delivery rows, no plaintext code in response.
- Invalid member count (2 and 6) and invalid member data.
- Duplicate team names and duplicate member emails (cross-team, case-insensitive, and within-request).
- Transaction rollback when a later registration step fails.
- Concurrent registrations with the same email create only one team and no orphan rows.
- Dispatch sends the same six-digit code to all members, marks deliveries `SENT`, and clears ciphertext.
- Retryable failure stays `PENDING`, retries with the same code, and clears ciphertext after success.
- Non-retryable failure marks the delivery `FAILED` and keeps ciphertext while other work remains.

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend package and tests | `cd backend && mvn -q package` | Passed; 11 tests run, 0 failures, 0 errors |
| Registration integration tests | Testcontainers PostgreSQL 17 + Flyway | 9 passed |
| Context and health tests | Testcontainers PostgreSQL 17 + Flyway | 2 passed |
| Compose validation | `docker compose config` | Passed |

Frontends were not modified in Milestone 2.

## Deviations and implementation notes

- Hash columns (`verification_code_hash`, `token_hash`, `sha256`) use `VARCHAR(64)` rather than `CHAR(64)` so Hibernate schema validation accepts them.
- `ResendEmailClient` constructs its `RestClient` directly with the configured base URL; Spring Boot 4 test contexts do not expose a `RestClient.Builder` bean by default.
- Registration rate limiting and a registration status endpoint are not implemented in Milestone 2.
- Email delivery is at-least-once from the outbox perspective; provider-side idempotency keys are not sent yet.

## Next milestone

Milestone 3 adds admin login/session/logout and participant code verification with persistent device-scoped sessions, rate limiting, CSRF protection, and authorization boundary tests.
