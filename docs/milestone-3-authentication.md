# Milestone 3 — Authentication and Sessions

This document records the Milestone 3 implementation of the Super Mario Hackathon backend.

## Scope

Milestone 3 adds:

- Admin login, current-admin lookup, and logout backed by Spring Security and Spring Session JDBC.
- Optional environment-based admin bootstrap with BCrypt password hashing.
- CSRF cookie tokens for cookie-authenticated state-changing requests.
- Failed-attempt rate limiting for admin login (per IP and account) and participant verification (per IP).
- Participant six-digit code verification with persistent, revocable, device-scoped sessions.
- Multiple simultaneous participant sessions per team, independent logout, and admin session listing/revocation scoped to a team.
- Authorization boundary tests for admin/participant role isolation and team-scoped session revocation.

Still out of scope: admin team/member/phase management, submissions, reviews, scoring, Supabase Storage, admin UI session revocation, code regeneration/resend, and registration rate limiting.

## Key implementation decisions

### Admin authentication

- `AdminAuthService` normalizes emails to lowercase and verifies the BCrypt hash with `BCryptPasswordEncoder`.
- Inactive admins and unknown emails receive the same `401 INVALID_CREDENTIALS` response as a wrong password.
- `AdminAuthController` invalidates any existing HTTP session on successful login, creates a fresh session, stores a `ROLE_ADMIN` `SecurityContext` in `HttpSessionSecurityContextRepository`, and returns the admin identity.
- Spring Session JDBC persists admin sessions in the `SPRING_SESSION` and `SPRING_SESSION_ATTRIBUTES` tables.
- The admin cookie is `ADMIN_SESSION` with `HttpOnly`, `SameSite=Lax`, path `/`, and `Secure` controlled by `COOKIE_SECURE`. The default server-side timeout is `12h`.
- `AdminBootstrap` creates an admin at startup only when both `ADMIN_EMAIL` and `ADMIN_PASSWORD` are set and no account with that email exists. It never overwrites an existing account or reactivates an inactive one. No public admin signup exists.
- Logout invalidates the server-side session and clears the security context.

### Participant authentication

- `ParticipantAuthService` hashes the submitted six-digit code with the configured HMAC pepper and looks up `teams.verification_code_hash`. The plaintext code is never used as a session token or stored in a session.
- Successful verification creates a 32-byte cryptographically random token encoded as Base64URL without padding.
- The browser receives the raw token in the `PARTICIPANT_SESSION` cookie (`HttpOnly`, `SameSite=Lax`, path `/`, `Secure` when `COOKIE_SECURE` is true or the request is secure). Default cookie and session lifetime is `30d`.
- `participant_sessions.token_hash` stores only the SHA-256 hex digest of the token; the raw token is never persisted.
- `ParticipantSessionService.authenticate` accepts only sessions that are not revoked and not expired, updates `last_seen_at`, and loads the team from the session's `team_id`.
- `ParticipantSessionAuthenticationFilter` runs before `AnonymousAuthenticationFilter`, authenticates the cookie into a `ROLE_PARTICIPANT` principal, and does not create an admin HTTP session.
- Each successful verification creates an independent session row, so multiple devices can be active at once. Logout revokes only the current session.
- `GET /api/v1/participant/me` derives the team exclusively from the authenticated session and reports phase unlock state from `team_phase_access`.

### Admin participant-session management

- `GET /api/v1/admin/teams/{teamId}/sessions` lists sessions for a team, including `active` computed from revocation and expiration timestamps.
- `DELETE /api/v1/admin/teams/{teamId}/sessions/{sessionId}` revokes a session only when it belongs to the given team and records the acting admin in `revoked_by_admin_id`.
- Unknown teams return `404 TEAM_NOT_FOUND`; unknown or out-of-team sessions return `404 SESSION_NOT_FOUND`.

### CSRF and security configuration

- CSRF uses `CookieCsrfTokenRepository.withHttpOnlyFalse()` with `XSRF-TOKEN` cookie and `X-XSRF-TOKEN` header.
- `GET /api/v1/auth/csrf` returns the header name and token and is public.
- CSRF is ignored only for public state-changing endpoints: `POST /api/v1/registration/teams`, `POST /api/v1/participant/auth/verify`, and `POST /api/v1/admin/auth/login`.
- Logout endpoints for both roles require a valid CSRF token.
- Role rules: `/api/v1/admin/**` requires `ROLE_ADMIN`; `/api/v1/participant/**` requires `ROLE_PARTICIPANT`; health, CSRF, registration, and login/verify are public.
- Request caching is disabled so unauthenticated requests do not create anonymous Spring Session rows.
- Custom `401 UNAUTHENTICATED` and `403 FORBIDDEN` responses use `application/problem+json` through `SecurityProblemWriter`.
- CORS allows the configured frontend origins with credentials and the `X-XSRF-TOKEN` header.

### Rate limiting

- `RateLimitService` is an in-memory per-instance fixed-window failure counter.
- Only failed attempts are recorded; successful logins/verifications do not consume the allowance.
- Admin login checks both per-IP and per-account keys with `ADMIN_LOGIN_MAX_ATTEMPTS` (default `10`) and `ADMIN_LOGIN_RATE_LIMIT_WINDOW` (default `5m`).
- Participant verification checks a per-IP key with `PARTICIPANT_VERIFY_MAX_ATTEMPTS` (default `100`) and `PARTICIPANT_VERIFY_RATE_LIMIT_WINDOW` (default `5m`).
- Exceeding a limit returns `429 RATE_LIMITED`.

## Database schema

Migration: `backend/src/main/resources/db/migration/V3__admin_sessions.sql`

Creates the Spring Session JDBC schema:

- `SPRING_SESSION`
- `SPRING_SESSION_ATTRIBUTES` with `ON DELETE CASCADE`

The `participant_sessions` table was already created in `V2__core_schema.sql`. Flyway owns all schema changes; Hibernate runs with `ddl-auto: validate`.

## Configuration

Environment variables added in `.env.example` and `application.yml`:

- `ADMIN_EMAIL`, `ADMIN_PASSWORD` — optional bootstrap admin credentials.
- `COOKIE_SECURE` — marks admin and participant cookies `Secure`; use `true` behind HTTPS.
- `ADMIN_SESSION_TIMEOUT` — Spring Session admin timeout (default `12h`).
- `PARTICIPANT_SESSION_COOKIE_MAX_AGE` — participant cookie and session lifetime (default `30d`).
- `ADMIN_LOGIN_MAX_ATTEMPTS`, `ADMIN_LOGIN_RATE_LIMIT_WINDOW` — admin login rate limit.
- `PARTICIPANT_VERIFY_MAX_ATTEMPTS`, `PARTICIPANT_VERIFY_RATE_LIMIT_WINDOW` — participant verification rate limit.

## Tests

`backend/src/test/java/com/supermariohackathon/auth/AuthIntegrationTest.java` covers:

- Bootstrap admin creation is idempotent, stores a BCrypt hash, and does not create a duplicate.
- Admin login creates a persistent Spring Session JDBC row and `ADMIN_SESSION` cookie; logout invalidates the session and blocks `/me`.
- Invalid credentials and inactive accounts return `401 INVALID_CREDENTIALS`.
- Admin login is rate-limited after the configured number of failed attempts.
- Participant verification creates a hashed session row, sets the `HttpOnly` participant cookie, returns team/phase state, and never stores the raw token or code.
- Unknown participant codes return `401 INVALID_TEAM_CODE` and are rate-limited.
- Invalid code format returns `400 VALIDATION_FAILED` without creating a session.
- Multiple devices create independent sessions and logout revokes only the current one.
- Logout requires a CSRF token.
- Admin and participant roles cannot access each other's endpoints.
- Admin session listing/revocation is scoped to the team and rejects out-of-team sessions.

Existing Milestone 2 registration tests and context/health tests remain part of the suite.

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend package and tests | `cd backend && mvn -q package` | Passed; 22 tests run, 0 failures, 0 errors |
| Auth integration tests | Testcontainers PostgreSQL 17 + Flyway | 11 passed |
| Registration integration tests | Testcontainers PostgreSQL 17 + Flyway | 9 passed |
| Context and health tests | Testcontainers PostgreSQL 17 + Flyway | 2 passed |
| Compose validation | `docker compose config` | Passed |

Frontends were not modified in Milestone 3.

## Deviations and implementation notes

- Boot 4 modularized Spring Session auto-configuration, so `pom.xml` uses `spring-boot-starter-session-jdbc` instead of only `org.springframework.session:spring-session-jdbc`.
- Boot 4 uses Jackson 3 (`tools.jackson.databind.ObjectMapper`) for the security Problem Details writer.
- Spring Security 7's `CsrfConfigurer` has no `accessDeniedHandler` method; CSRF failures therefore use the shared `AccessDeniedHandler` and return `403 FORBIDDEN`.
- A `DefaultCookieSerializerCustomizer` explicitly configures the admin cookie so embedded and MockMvc contexts consistently use `ADMIN_SESSION` with `HttpOnly` and `SameSite=Lax`.
- Rate limiting is in-memory and per backend instance. A shared store is needed before horizontal scaling; deployment rate-limit tuning remains part of Milestone 8.
- Participant session lifetime is configurable and defaults to 30 days; admin session timeout defaults to 12 hours. These defaults are implementation choices, not final product policy.
- Participant code regeneration/resend and registration rate limiting are not implemented yet.
