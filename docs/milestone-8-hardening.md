# Milestone 8 — Hardening (deployment pending)

This document records the M8 hardening work implemented on 2026-12-22 after the owner's decisions.

## Owner decisions (2026-12-22)

1. **Topology: Option A** — one parent domain for all apps (same-site; existing `SameSite=Lax` cookies keep working).
2. **Single backend instance** for the event (in-memory rate limiting stays valid).
3. **Code resend: yes** — implemented (see below).
4. **Registration rate limiting: yes** — implemented.
5. **Admin provisioning** — seed runbook chosen over an admin-management API; 5 organizer accounts (Fedi, Amine, Ayoub, Mouadh, Louay) with randomly generated passwords shared out-of-band by the owner; only BCrypt hashes are committed (`docs/runbooks/admin-seed.sql`).
6. **Session/limit defaults confirmed** (30d participant, 12h admin, existing login/verify limits).
7. **Resend provisioned; Supabase pending** — storage stays adapter-ready (`STORAGE_PROVIDER=local` until the project exists).

Scope constraints: the **admin platform is the event frontend**; the registration app is experimental only; the participant experience will be built by other teams against the backend. The **backend API contract is frozen for external consumers** — all M8 backend changes are additive (new endpoint, internal hardening); no existing request/response shape changed. The `submit-cli` spec rules were explicitly **not** adopted (see `submission-lint-gaps.md`).

## Implemented

### Proxy-aware rate limiting
`server.forward-headers-strategy: ${FORWARD_HEADERS_STRATEGY:framework}` — behind the edge proxy, `getRemoteAddr()` resolves the real client IP, making the existing admin-login and participant-verify per-IP limits meaningful. Runbook requires the edge to **overwrite** `X-Forwarded-*` and never expose the backend directly (spoofing caveat documented).

### Registration rate limiting
`RegistrationController` counts every request that reaches the handler per client IP (default **10 / 5 min**, `REGISTRATION_MAX_ATTEMPTS` / `REGISTRATION_RATE_LIMIT_WINDOW`); excess → `429 RATE_LIMITED`. Bean-Validation-rejected payloads do not count (they consume no resources). No API shape change.

### Resend idempotency
`ResendEmailClient.sendTeamCode` gained an overload with an `Idempotency-Key` header; `EmailDispatchService` passes `team-code-{deliveryId}` so provider retries cannot duplicate sends within Resend's idempotency window. The 3-arg method remains for compatibility.

### Code resend / regeneration
`POST /api/v1/admin/teams/{teamId}/code/resend` (`AdminTeamCodeService`, admin + CSRF, team row lock):

- Ciphertext present (delivery incomplete): requeue non-`SENT` deliveries for current members; create deliveries for members added after registration; code unchanged.
- Ciphertext cleared (fully delivered): generate a new unique code, bump `verification_code_generation`, replace hash + ciphertext, queue deliveries for all current members; **old code stops verifying**; existing participant sessions remain valid.
- `SENT` deliveries are never repeated. Audit: `CODE_RESENT` / `CODE_REGENERATED` (generations, queued count, member count — never the code). Async dispatch triggered after commit via the existing event listener.
- Response: `{ teamId, codeGeneration, regenerated, queuedDeliveryCount }`.

Admin UI: Team detail → "Team code" card → Resend code → confirmation dialog explaining the regeneration case → result notice.

### CI
`.github/workflows/ci.yml`: backend (`mvn -B test`, Temurin 21, Testcontainers on the runner) + frontend matrix (registration/participant/admin: `npm ci`, lint, test, build; Node 22).

### Provisioning & runbooks
- `docs/runbooks/admin-seed.sql` — idempotent insert of the 5 accounts (BCrypt hashes only).
- `docs/runbooks/admin-provisioning.md` — apply/rotate/deactivate/add accounts.
- `docs/runbooks/deployment.md` — Option A topology, production env checklist, proxy requirements (forwarded headers, ≥21 MB body size, timeouts), Supabase Storage activation + privacy smoke test, backups, failed-delivery monitoring query, event-day checklist, post-deploy smoke journey.
- `.env.example` — new rate-limit/forwarded-header variables.

## Tests

- `RegistrationRateLimitIntegrationTest` (2): per-IP limit enforced; service-level failures count toward it.
- `TeamCodeResendIntegrationTest` (4): requeue of FAILED + delivery for a newly added member; SENT untouched; regeneration when ciphertext cleared (generation 2, new hash, old code 401, new code verifies, audit); authorization/CSRF/404.
- Existing suites updated for the additive changes (4-arg email client stubs, `SecurityProperties` constructor, rate-limiter reset).

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend tests | `cd backend && mvn test` | Passed; **70 tests**, 0 failures |
| Admin lint/test/build | `npm run lint && npm run test && npm run build` | Passed; **22 tests**; 0 lint errors (6 pre-existing fetch-pattern warnings) |
| Registration/participant | unchanged in M8 | 14 / 18 tests (from M7c) |

## Pending (owner/hosting actions, not code)

- Choose hosting providers + domain; set production env per the deployment runbook.
- Provision Supabase project + private `submissions` bucket; flip `STORAGE_PROVIDER=supabase`; run the privacy smoke test.
- Verify the Resend sending domain; send a real test registration email.
- Apply `admin-seed.sql` to production; distribute passwords (already shared by the owner).
- Enable backups + restore drill; run the event-day checklist and post-deploy smoke journey.
