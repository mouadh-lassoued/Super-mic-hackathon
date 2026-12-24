# API Contract (Planned)

> Milestones 1–6 implement all endpoints below except the participant 3D integration contract (to be defined). Frontend integration (M7) and deployment hardening (M8) remain.

## Conventions

- Base path: `/api/v1`.
- JSON request/response bodies.
- Errors use RFC 9457 `application/problem+json` with `title`, `status`, `detail`, `instance`, and a stable `code` property.
- Participant identity is derived only from the authenticated participant session, never from a client-supplied team ID.
- Admin endpoints require an authenticated admin session.
- Lists use pagination (`page`, `size`) and stable IDs.
- Cookie-authenticated state-changing requests require a CSRF token: call `GET /api/v1/auth/csrf` and send the returned token in the `X-XSRF-TOKEN` header. The token is also available in the non-`HttpOnly` `XSRF-TOKEN` cookie.

Error example:

```json
{
  "type": "about:blank",
  "title": "Validation failed",
  "status": 400,
  "detail": "Request validation failed",
  "instance": "/api/v1/registration/teams",
  "code": "VALIDATION_FAILED",
  "errors": [{ "field": "members", "message": "Team must contain between 3 and 5 members" }]
}
```

## Health

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/health` | Public | Basic application health |
| GET | `/actuator/health` | Public | Actuator health |

## CSRF

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/auth/csrf` | Public | Return CSRF header name and token; sets `XSRF-TOKEN` cookie |

Response `200`:

```json
{
  "headerName": "X-XSRF-TOKEN",
  "token": "..."
}
```

## Registration

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/api/v1/registration/teams` | Public; rate limiting planned | Register a team with 3–5 members |

Request:

```json
{
  "name": "Team Mushroom",
  "members": [
    { "fullName": "Mario Rossi", "email": "mario@example.com", "university": "Uni", "phone": "+216 20 123 456" },
    { "fullName": "Luigi Bianchi", "email": "luigi@example.com", "phone": "+216 20 123 457" },
    { "fullName": "Peach Moreau", "email": "peach@example.com", "university": "Uni", "phone": "+216 20 123 458" }
  ]
}
```

`name` is the confirmed team-level registration field. Team names and member emails are unique case-insensitively. Each member requires `fullName`, `email`, and `phone` (≤ 30 chars, added in V5; trimmed, no format restriction); `university` (≤ 200 chars) is optional. A missing or blank phone returns `400 VALIDATION_FAILED`.

Response `201`:

```json
{
  "teamId": "7f1c8c30-7e52-4a0d-9e6e-0a1b2c3d4e5f",
  "memberCount": 3,
  "message": "Registration received. The verification code is being sent to all members."
}
```

The plaintext verification code is never returned in the response or placed in a URL. Registration errors use Problem Details `code` values: `VALIDATION_FAILED` (400), `TEAM_SIZE_INVALID` (400), `TEAM_NAME_TAKEN` (409), `EMAIL_ALREADY_REGISTERED` (409), and `RATE_LIMITED` (429). Since M8, registration attempts are rate-limited per client IP (default 10 per 5 minutes, `REGISTRATION_MAX_ATTEMPTS` / `REGISTRATION_RATE_LIMIT_WINDOW`); requests rejected by Bean Validation do not count toward the limit. Email delivery is committed asynchronously with retries, so the `201` response confirms registration rather than confirmed delivery. Resend requests carry a per-delivery `Idempotency-Key` to prevent duplicate provider sends on retry.

## Participant authentication

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/api/v1/participant/auth/verify` | Public, rate-limited | Exchange six-digit code for a device session |
| POST | `/api/v1/participant/auth/logout` | Participant + CSRF | Revoke current session |
| GET | `/api/v1/participant/me` | Participant | Current team, phase access, and submission state |

Verify request/response:

```json
{ "code": "042817" }
```

```json
{
  "team": { "id": "7f1c8c30-...", "name": "Team Mushroom" },
  "phases": {
    "PROBLEM": { "unlocked": false },
    "IDEATE_BUILD": { "unlocked": false },
    "PITCH": { "unlocked": false }
  },
  "submissions": {
    "PROBLEM": null,
    "IDEATE_BUILD": null,
    "PITCH": null
  }
}
```

Since Milestone 5, both responses also include a `submissions` map with the latest submission state per controllable phase: `null` when the team has never submitted, otherwise `{ "versionNumber", "status", "rejectionNote", "resubmissionAllowed", "submittedAt" }` (review fields are `null` while pending).

On success, the response sets the opaque `PARTICIPANT_SESSION` cookie (`HttpOnly`, `SameSite=Lax`, `Secure` when configured; default lifetime `30d`). The database stores only the SHA-256 hash of the session token. The six-digit code is never stored as a session token. Each successful verification creates an independent session, so multiple devices can be active simultaneously. Invalid codes return `401 INVALID_TEAM_CODE`; attempts are rate-limited per IP and return `429 RATE_LIMITED`. Invalid code format returns `400 VALIDATION_FAILED`.

Logout revokes the current `participant_sessions` row and clears the cookie. A participant cookie cannot access admin endpoints; admin sessions cannot access participant endpoints.

## Participant submissions

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/participant/phases/{phaseCode}/submissions` | Participant | Own submission versions for a phase |
| POST | `/api/v1/participant/phases/{phaseCode}/submissions` | Participant + CSRF | Submit deliverables for an unlocked phase (JSON) |

Since M9 (owner decision 2026-12-22), submissions are **structured text blocks plus links — no file uploads**. `POST` takes an `application/json` body:

```json
{
  "texts": {
    "PROBLEM": "Quel est le problème…",
    "REFRAMED_QUESTION": "…",
    "OPTIMAL_IMPACT": "…",
    "POSSIBLE_SOLUTIONS": "…",
    "CONTEXT_CONSTRAINTS": "…",
    "PITCH": "…"
  },
  "links": {
    "BMC_CANVA": "https://canva.com/...",
    "IMPLEMENTATION": { "kind": "GITHUB", "url": "https://github.com/..." },
    "GRAPHIC_CHARTER": "https://...",
    "MARKETING_PLAN": "https://...",
    "INSTAGRAM": "https://instagram.com/..."
  },
  "genericLinks": [{ "label": "Deck", "url": "https://..." }]
}
```

Text rules:

- Required blocks per phase (all required, trimmed, non-blank, at most **10 000 characters** each; unknown blocks rejected):
  - `PROBLEM`: `PROBLEM`, `REFRAMED_QUESTION`, `OPTIMAL_IMPACT`, `POSSIBLE_SOLUTIONS`, `CONTEXT_CONSTRAINTS`, `PITCH` (the six requirement questions).
  - `IDEATE_BUILD`: `MVP`, `SDG_INTERSECTION`, `WRITTEN_PITCH`, `FEASIBILITY_TIMELINE` (the four requirement questions).
  - `PITCH`: `PITCH` (single free-text block; no invented rubric).
- Content-level rules (e.g. the 4-line pitch limit) remain manual review, enforced through rejection + permitted resubmission.

Link rules:

- `links` is accepted **only for `IDEATE_BUILD`**, where all five named types are required; unknown link fields are rejected. URLs must be syntactically valid `http`/`https` URLs of at most 2048 characters. `IMPLEMENTATION` requires `kind` (`GITHUB` or `VIDEO`) plus `url`. The backend never fetches submitted URLs.
- `genericLinks` is accepted **only for `PROBLEM` and `PITCH`**: optional, at most **10** entries, each with an optional `label` (≤ 100 characters) and a required `http`/`https` URL (same syntax rules). Order is preserved.

`GET` returns a JSON array ordered by version descending. Each item contains `id`, `phaseCode`, `versionNumber`, `status`, `submittedAt`, `texts` (block key → content, in phase order), `links`, `genericLinks` (`label`, `url`), and `review` (`null` while pending; otherwise `decision`, `rejectionNote`, `resubmissionAllowed`, `reviewedByAdminId`, `reviewedAt`). `POST` returns `201` with the same shape.

Rules enforced by the backend:

- Phase must be unlocked for the session's team; the team is derived exclusively from the participant session.
- A new version is allowed only when there is no prior submission or the latest version was `REJECTED` with `resubmission_allowed = true`.
- Participants cannot set status, score, reviewer, or approval state.
- Submission rows, text blocks, and links are inserted atomically under a team row lock.

### Submission errors

| Status | Code | Meaning |
|---|---|---|
| 400 | `INVALID_PHASE` | Unknown phase code |
| 400 | `PHASE_NOT_CONTROLLABLE` | `REGISTER` does not accept submissions |
| 400 | `TEXTS_INVALID` | Missing/blank/oversized text block or unknown block key (includes an `errors` array) |
| 400 | `LINKS_INVALID` | Missing/invalid named links, invalid URL or kind, or `links` sent for a non-`IDEATE_BUILD` phase (includes an `errors` array) |
| 400 | `GENERIC_LINKS_INVALID` | Too many generic links, invalid URL/label, or `genericLinks` sent for `IDEATE_BUILD` (includes an `errors` array) |
| 400 | `VALIDATION_FAILED` | Invalid review decision, or approval with note/resubmission flag |
| 403 | `PHASE_LOCKED` | Phase is locked for the session's team |
| 404 | `SUBMISSION_NOT_FOUND` | Unknown submission ID |
| 409 | `RESUBMISSION_NOT_ALLOWED` | Latest submission is not a rejection permitting resubmission |
| 409 | `SUBMISSION_NOT_PENDING` | Submission already reviewed |

## Admin authentication

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/api/v1/admin/auth/login` | Public, rate-limited | Admin login |
| POST | `/api/v1/admin/auth/logout` | Admin + CSRF | End admin session |
| GET | `/api/v1/admin/auth/me` | Admin | Current admin identity |

Login request:

```json
{ "email": "admin@example.com", "password": "..." }
```

Login response `200`:

```json
{ "id": "3f1c8c30-...", "email": "admin@example.com", "displayName": "Administrator" }
```

Successful login creates a server-side Spring Session JDBC session and sets the `ADMIN_SESSION` cookie (`HttpOnly`, `SameSite=Lax`, `Secure` when configured; default timeout `12h`). Invalid credentials or inactive accounts return `401 INVALID_CREDENTIALS`. Login is rate-limited per IP and account; excess attempts return `429 RATE_LIMITED`. Logout invalidates the session and clears the cookie. Admin accounts are provisioned via environment-based bootstrap or internal seed, never through a public signup endpoint.

## Admin participant sessions

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/teams/{teamId}/sessions` | Admin | List participant sessions for a team |
| DELETE | `/api/v1/admin/teams/{teamId}/sessions/{sessionId}` | Admin | Revoke a participant session for a team |

The session ID in the path is the `participant_sessions.id` UUID, scoped to `{teamId}`. Unknown or out-of-team sessions return `404 SESSION_NOT_FOUND`. Revoking a session marks it revoked; subsequent requests with that session cookie return `401 UNAUTHENTICATED`. The list endpoint currently returns a JSON array of session objects (`id`, `createdAt`, `lastSeenAt`, `expiresAt`, `revokedAt`, `active`) rather than a paginated envelope.

## Authentication errors

| Status | Code | Meaning |
|---|---|---|
| 401 | `UNAUTHENTICATED` | Missing, expired, revoked, or invalid session |
| 401 | `INVALID_CREDENTIALS` | Admin login rejected |
| 401 | `INVALID_TEAM_CODE` | Participant code rejected |
| 403 | `FORBIDDEN` | Authenticated principal lacks the required role, or a cookie-authenticated request is missing/invalid CSRF token |
| 429 | `RATE_LIMITED` | Too many failed authentication attempts |

## Admin team management

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/teams` | Admin | Search/list teams with pagination |
| GET | `/api/v1/admin/teams/{teamId}` | Admin | Team details, members, access, active session count |
| PATCH | `/api/v1/admin/teams/{teamId}` | Admin | Rename the team |
| DELETE | `/api/v1/admin/teams/{teamId}` | Admin + CSRF | Permanently delete a team and all related data |
| POST | `/api/v1/admin/teams/{teamId}/code/resend` | Admin + CSRF | Resend or regenerate the team verification code |
| POST | `/api/v1/admin/teams/{teamId}/members` | Admin | Add member (max 5) |
| PATCH | `/api/v1/admin/teams/{teamId}/members/{memberId}` | Admin | Edit member |
| DELETE | `/api/v1/admin/teams/{teamId}/members/{memberId}` | Admin | Remove member (min 3; no exception) |

`GET /api/v1/admin/teams` accepts optional `q` (case-insensitive substring match against team name, member full name, or member email), `page` (default `0`, minimum `0`), and `size` (default `20`, range `1`–`100`). Results are ordered by lowercased team name then ID. Team summaries include `memberCount`, a `phases` map for `PROBLEM`, `IDEATE_BUILD`, and `PITCH`, and `activeParticipantSessionCount`:

```json
{
  "items": [
    {
      "id": "7f1c8c30-...",
      "name": "Team Mushroom",
      "memberCount": 3,
      "phases": { "PROBLEM": true, "IDEATE_BUILD": false, "PITCH": false },
      "activeParticipantSessionCount": 1,
      "createdAt": "2026-01-01T10:00:00Z",
      "updatedAt": "2026-01-01T10:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

Team detail returns `id`, `name`, `memberCount`, `members`, `phases` (an array of phase-access objects), `activeParticipantSessionCount`, `createdAt`, and `updatedAt`. Only the team name is editable at team level; `PATCH` accepts `{ "name": "Team Mushroom Renamed" }` and returns the updated detail. Team names remain unique case-insensitively.

Member add/edit requires `fullName`, `email`, and `phone` (≤ 30 chars); `university` is optional. `PATCH` takes the full member object, so `phone` must be sent on every edit:

```json
{ "fullName": "Toad", "email": "toad@example.com", "university": "Uni", "phone": "+216 20 123 456" }
```

The backend trims names, lowercases emails, and treats a blank `university` as `null`. A missing or blank `phone` returns `400 VALIDATION_FAILED`. Member responses include `phone`, which is `null` only for members registered before V5. Member emails remain globally unique case-insensitively. Adding a sixth member returns `409 TEAM_MEMBER_LIMIT_REACHED`; removing a member when three remain returns `409 TEAM_MEMBER_MINIMUM_REQUIRED`. Member additions and edits do not issue or resend the team verification code. Team/member mutations lock the team row and write audit records in the same transaction.

`DELETE /api/v1/admin/teams/{teamId}` returns `204` and permanently deletes the team under a row lock: members, phase access, participant sessions, email deliveries, scores, and **all submissions with their text blocks, links, and reviews**. A `TEAM_DELETED` audit record captures a snapshot (name, members, phase states, submission count) in the same transaction. Unknown teams return `404 TEAM_NOT_FOUND`. The admin UI requires an explicit confirmation dialog stating the team name and consequences. Participant sessions of a deleted team stop authenticating immediately.

`POST /api/v1/admin/teams/{teamId}/code/resend` (M8) returns `200`:

```json
{ "teamId": "7f1c8c30-...", "codeGeneration": 2, "regenerated": true, "queuedDeliveryCount": 3 }
```

Behavior under a team row lock: while the code ciphertext still exists (delivery incomplete), failed/pending deliveries for current members are requeued and members added after registration receive a delivery — the code itself is unchanged (`regenerated: false`). Once the code was delivered to everyone the ciphertext is cleared and the old code is unrecoverable, so a **new code is generated** (`regenerated: true`), the generation is bumped, the old code stops verifying, and all current members receive the new code by email. Already-`SENT` deliveries are never re-sent. Existing participant sessions remain valid in both cases. Writes a `CODE_RESENT` or `CODE_REGENERATED` audit record (generations, queued count, member count — never the code) and triggers async dispatch after commit. Unknown teams return `404 TEAM_NOT_FOUND`. The admin UI requires explicit confirmation explaining the regeneration case.

## Phase access

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/phases` | Admin | Phase metadata in sort order |
| GET | `/api/v1/admin/teams/{teamId}/phase-access` | Admin | Access state for one team |
| PUT | `/api/v1/admin/teams/{teamId}/phases/{phaseCode}/access` | Admin | Lock/unlock one phase for one team |
| POST | `/api/v1/admin/phases/{phaseCode}/access/bulk-unlock` | Admin | Unlock for selected teams or all teams |

`GET /api/v1/admin/phases` returns phase metadata (`code`, `label`, `maxScore`, `controllable`, `sortOrder`) for `REGISTER`, `PROBLEM`, `IDEATE_BUILD`, and `PITCH`. `GET /api/v1/admin/teams/{teamId}/phase-access` returns an array of `{ "phaseCode", "unlocked", "unlockedAt", "updatedByAdminId", "updatedAt" }` for the three controllable phases.

`PUT .../access` accepts `{ "unlocked": true }` or `{ "unlocked": false }` and returns the updated phase-access object. Phases can be unlocked in any order. `REGISTER` cannot be locked or unlocked and returns `400 PHASE_NOT_CONTROLLABLE`. An unknown phase returns `400 INVALID_PHASE`.

Bulk unlock request:

```json
{
  "teamIds": ["7f1c8c30-...", "8a2d9d41-..."],
  "allTeams": false,
  "expectedAffectedCount": 2
}
```

For all teams, send `{ "allTeams": true, "expectedAffectedCount": 37 }`. Provide exactly one scope (`allTeams=true` or non-empty `teamIds`); otherwise return `400 BULK_SCOPE_INVALID`. `expectedAffectedCount` counts only teams currently locked for that phase; already-unlocked teams are not counted. A mismatch returns `409 BULK_COUNT_MISMATCH` with `currentAffectedCount` and `phaseCode`, and no changes or audit records are committed. Success returns:

```json
{
  "phaseCode": "PROBLEM",
  "allTeams": false,
  "affectedCount": 2,
  "affectedTeamIds": ["7f1c8c30-...", "8a2d9d41-..."]
}
```

Bulk unlock writes one `PHASE_BULK_UNLOCKED` summary and one `PHASE_UNLOCKED` audit entry per affected team in the same transaction. If the affected count is zero, no bulk audit record is written.

### Admin management errors

| Status | Code | Meaning |
|---|---|---|
| 404 | `TEAM_NOT_FOUND` | Unknown team ID |
| 404 | `MEMBER_NOT_FOUND` | Unknown member, or member does not belong to the team |
| 409 | `TEAM_NAME_TAKEN` | Another team already uses the name (case-insensitive) |
| 409 | `EMAIL_ALREADY_REGISTERED` | Another member already uses the email (case-insensitive) |
| 409 | `TEAM_MEMBER_LIMIT_REACHED` | Team already has 5 members |
| 409 | `TEAM_MEMBER_MINIMUM_REQUIRED` | Team already has 3 members |
| 400 | `INVALID_PHASE` | Unknown phase code |
| 400 | `PHASE_NOT_CONTROLLABLE` | Attempted to lock/unlock `REGISTER` |
| 400 | `BULK_SCOPE_INVALID` | Bulk request did not specify exactly one valid scope |
| 409 | `BULK_COUNT_MISMATCH` | `expectedAffectedCount` did not match `currentAffectedCount` |

## Admin submissions and reviews

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/submissions` | Admin | Filter by phase/status/team/resubmission |
| GET | `/api/v1/admin/submissions/{submissionId}` | Admin | Detail, text blocks, links, review history |
| POST | `/api/v1/admin/submissions/{submissionId}/reviews` | Admin | Approve or reject |

`GET /api/v1/admin/submissions` accepts optional `phase` (`PROBLEM`, `IDEATE_BUILD`, `PITCH`), `status` (`PENDING_REVIEW`, `APPROVED`, `REJECTED`), `teamId`, `resubmissionAllowed` (matches submissions whose review carries that flag), `page` (default `0`), and `size` (default `20`, max `100`). Results are ordered by `submittedAt` descending, then ID, in the standard paginated envelope. Items contain `id`, `teamId`, `teamName`, `phaseCode`, `versionNumber`, `status`, `submittedAt`, `resubmissionAllowed` (`null` while unreviewed), and `reviewedAt`.

Submission detail returns `id`, `team` (`id`, `name`), `phaseCode`, `versionNumber`, `status`, `submittedAt`, `texts` (block key → content, in phase order), `links`, `genericLinks`, `review`, and `versions` — all versions of the same team/phase ordered descending, each with its own review summary — preserving the full submission and review history.

Review request:

```json
{
  "decision": "REJECTED",
  "rejectionNote": "Missing Instagram video.",
  "resubmissionAllowed": true
}
```

Reviews require `PENDING_REVIEW` status (row-locked), are limited to one immutable review per submission version, and return `201`. `APPROVED` reviews cannot carry a rejection note or resubmission permission. Approval never unlocks a phase. Each review writes a `SUBMISSION_APPROVED` or `SUBMISSION_REJECTED` audit record (old/new status, note, resubmission flag, team/phase/version metadata) in the same transaction.

## Scoring

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/teams/{teamId}/scores` | Admin | Phase scores and total for a team |
| PUT | `/api/v1/admin/teams/{teamId}/phases/{phaseCode}/score` | Admin + CSRF | Enter/update a phase score |
| GET | `/api/v1/admin/scores` | Admin | Score overview for all teams (paginated) |

Score request:

```json
{ "score": 17.5 }
```

Maximums are 20 / 20 / 60, enforced from the seeded `phases` table. Scores must be `>= 0`, within the phase maximum (`400 SCORE_OUT_OF_RANGE`), and have at most two decimal places (`400 VALIDATION_FAILED`). `REGISTER` is not scored (`400 PHASE_NOT_CONTROLLABLE`).

Team scores response (`GET .../scores`, `PUT .../score`, and items of `GET /scores`):

```json
{
  "teamId": "7f1c8c30-...",
  "teamName": "Team Mushroom",
  "phases": {
    "PROBLEM": {
      "phaseCode": "PROBLEM", "scored": true, "score": 17.5, "maxScore": 20,
      "enteredByAdminId": "3f1c8c30-...", "updatedByAdminId": "3f1c8c30-...",
      "createdAt": "2026-01-01T10:00:00Z", "updatedAt": "2026-01-01T10:00:00Z"
    },
    "IDEATE_BUILD": { "phaseCode": "IDEATE_BUILD", "scored": false, "score": null, "maxScore": 20,
      "enteredByAdminId": null, "updatedByAdminId": null, "createdAt": null, "updatedAt": null },
    "PITCH": { "phaseCode": "PITCH", "scored": false, "score": null, "maxScore": 60,
      "enteredByAdminId": null, "updatedByAdminId": null, "createdAt": null, "updatedAt": null }
  },
  "total": { "score": 17.5, "maxScore": 100, "complete": false }
}
```

An unscored phase is `scored: false` with `score: null` — never a silent zero. `total.score` is `null` when nothing is scored, otherwise the sum of scored phases; `total.complete` is true only when all three phases are scored. `GET /api/v1/admin/scores` uses the standard paginated envelope (`page`, `size` default `20`, max `100`), ordered by lowercased team name then ID.

Scores are independent of submission approval and phase access: entering a score never changes a submission status or unlocks a phase, and reviews never change scores. Updates lock the team row, record `enteredByAdminId` (first entry) and `updatedByAdminId` (every change), and write `SCORE_ENTERED` / `SCORE_UPDATED` audit records with old/new values in the same transaction. Re-entering the identical value is a no-op without an audit record.

## Dashboard

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/dashboard` | Admin | Aggregate teams, access, submissions, scores, and sessions |

Response:

```json
{
  "teams": { "totalTeams": 40, "totalMembers": 150 },
  "phaseAccessUnlocked": { "PROBLEM": 12, "IDEATE_BUILD": 8, "PITCH": 3 },
  "submissions": { "pendingReview": 5, "approved": 10, "rejected": 3, "resubmissionAllowed": 2 },
  "scores": { "fullyScoredTeams": 4, "averageTotal": 55.25 },
  "sessions": { "activeParticipantSessions": 61 }
}
```

`submissions.resubmissionAllowed` counts rejection reviews currently permitting resubmission. `scores.averageTotal` averages the totals of fully scored teams only (`null` when none). The endpoint supports ETag/If-None-Match (weak ETags via `ShallowEtagHeaderFilter`; unchanged payloads return `304`) and is designed for ~5s polling by the admin frontend. Event-wide closure is explicitly out of scope.

## Audit logs

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/audit-logs` | Admin | Read the audit trail (all admins have equal access) |

Optional filters: `action` (e.g. `TEAM_UPDATED`, `TEAM_DELETED`, `CODE_RESENT`, `CODE_REGENERATED`, `MEMBER_ADDED`, `MEMBER_UPDATED`, `MEMBER_REMOVED`, `PHASE_UNLOCKED`, `PHASE_LOCKED`, `PHASE_BULK_UNLOCKED`, `SUBMISSION_APPROVED`, `SUBMISSION_REJECTED`, `SCORE_ENTERED`, `SCORE_UPDATED`), `entityType`, `entityId`, `actorAdminId`; plus `page`/`size` (default `20`, max `100`). Ordered by newest first. Items contain `id`, `actorAdminId`, `action`, `entityType`, `entityId`, `oldValue`, `newValue`, `metadata` (parsed JSON objects or `null`), and `createdAt`. Audit records never contain verification codes, session tokens, passwords, or submission text content.
