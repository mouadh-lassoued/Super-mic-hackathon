# Security Architecture

Security is a core requirement. React visibility is never treated as authorization.

## Administrator authentication

- Spring Security with server-side sessions stored in Spring Session JDBC and an `HttpOnly`, `SameSite=Lax`, `Secure`-when-configured `ADMIN_SESSION` cookie (default server timeout `12h`).
- Admin passwords stored using BCrypt; plaintext passwords are never stored or logged.
- Login rate-limited per IP and account using a configurable failed-attempt window.
- All admins have equal permissions; no role hierarchy or public admin signup.
- CSRF protection enabled for cookie-authenticated state-changing requests.
- Admin accounts are provisioned internally (seed/CLI), not through an API.

## Participant authentication

- Each team has one shared six-digit verification code, sent to every member.
- The database stores only a keyed HMAC-SHA256 hash of the code using a server-side pepper.
- Verification is rate-limited per IP and uses generic failure responses.
- Successful verification creates an independent, revocable participant session row for that device.
- The browser receives a random 256-bit opaque session token in an `HttpOnly`, `SameSite=Lax`, `Secure`-when-configured `PARTICIPANT_SESSION` cookie; the database stores only its SHA-256 hash.
- The six-digit code is never used as a session token and never appears in URLs, logs, or API responses.
- Multiple devices can hold simultaneous independent sessions for the same team.
- Session lifetime is configurable (default `30d`); logout revokes the current session and admins can revoke team-scoped sessions. Code regeneration/resend policy remains open; the schema supports it without committing to a policy.

## Authorization boundaries

- Participant endpoints derive the team exclusively from the authenticated session. Client-supplied team IDs are never trusted for ownership.
- Every protected participant operation checks phase unlock state in the backend.
- Admin endpoints require an authenticated admin principal.
- Object-level authorization must be tested for IDOR: a participant cannot read or modify another team's data by changing IDs.
- Phase unlock state, submission approval, and scores are separate concepts enforced independently.

## CORS and cookies

- CORS allows only the configured frontend origins with credentials enabled.
- Cookie-authenticated mutations require CSRF protection (cookie token + `X-XSRF-TOKEN` header).
- Deployment should ideally place frontends and API under the same parent site so `SameSite=Lax` cookies work without third-party-cookie issues. Cross-site deployment requires `SameSite=None; Secure` and careful browser testing.

## File upload security

- Storage adapter (Milestone 5): private Supabase Storage bucket in production (`STORAGE_PROVIDER=supabase`); local filesystem for development/tests (`STORAGE_PROVIDER=local`). No public bucket access.
- Uploads pass through Spring Boot and are validated for size (default 20 MB cap), declared MIME type, extension, and actual content (PDF magic bytes). All phases currently accept PDF only; the Pitch Deck format policy is a documented assumption pending confirmation.
- Storage keys are backend-generated; original filenames are sanitized and stored as metadata only.
- Downloads require backend authorization (`GET .../download-url` is admin-only); short-lived provider-signed URLs (Supabase) or one-time, unguessable token URLs (local) are returned with `Cache-Control: no-store`.
- Uploaded active content (HTML/SVG/JS) is rejected by the PDF-only validation; downloads use `Content-Disposition: attachment` and `X-Content-Type-Options: nosniff`.
- Supabase service-role credentials never leave the backend.

## URL submissions

- Validate `http`/`https` syntax and length.
- Never fetch submitted URLs from the backend (SSRF avoidance).
- Render external links with safe attributes (`rel="noopener noreferrer"`).

## Secrets and logging

- Secrets come from environment variables or a secret manager: database credentials, Supabase keys, Resend API key, code-hashing pepper.
- No privileged keys in React bundles or `VITE_*` variables.
- Logs must never include verification codes, session tokens, passwords, or file contents.

## Audit logging

Sensitive administrative actions are appended to `audit_logs` in the same transaction as the change:

- Team rename, team deletion (snapshot of members, phase states, submission count), and member add/edit/remove.
- Individual phase lock/unlock.
- Bulk phase unlock (phase, requested scope, affected count, and per-team unlock entries).
- Submission approval/rejection and resubmission permission changes.
- Score creation and modification (old and new values).
- Admin download requests where operationally useful.

Audit records include actor, action, entity, timestamp, and before/after values without secrets. Team and member changes lock the team row before rechecking limits; bulk unlock locks the target team rows, validates the expected affected count before mutating, and writes no audit records when the count mismatches. Score entry/modification locks the team row and records `SCORE_ENTERED`/`SCORE_UPDATED` with old/new values.

Since Milestone 6, every admin can read the audit trail through `GET /api/v1/admin/audit-logs` (filters: action, entity type/ID, actor; paginated, newest first). Read access is admin-only; there is no participant or public audit endpoint.

Milestone 8 additions:

- Registration is rate-limited per client IP (default 10 attempts / 5 min, configurable); admin login and participant verification limits are unchanged.
- Client IPs for rate limiting resolve through `X-Forwarded-*` (`server.forward-headers-strategy: framework`). This is only safe behind an edge proxy that **overwrites** these headers; the backend must never be exposed directly.
- Admin code resend (`POST /admin/teams/{teamId}/code/resend`): requeues incomplete deliveries while the ciphertext exists; otherwise regenerates the code (generation bump, old code invalidated) and emails all current members. `SENT` deliveries are never repeated. Audit actions `CODE_RESENT` / `CODE_REGENERATED` never contain the code. Existing participant sessions survive resend/regeneration.
- Resend provider requests carry a per-delivery `Idempotency-Key`, eliminating duplicate sends on retry within the provider's idempotency window.
