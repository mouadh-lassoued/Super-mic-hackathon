# API Contract (Planned)

> Milestones 1–4 implement the health, registration, authentication, admin team management, and phase-access endpoints below. Remaining endpoints are the approved target contract for later milestones.

## Conventions

- Base path: `/api/v1`.
- JSON request/response bodies; multipart only for file submissions.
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
    { "fullName": "Mario Rossi", "email": "mario@example.com", "university": "Uni" },
    { "fullName": "Luigi Bianchi", "email": "luigi@example.com" },
    { "fullName": "Peach Moreau", "email": "peach@example.com", "university": "Uni" }
  ]
}
```

`name` is the confirmed team-level registration field. Team names and member emails are unique case-insensitively.

Response `201`:

```json
{
  "teamId": "7f1c8c30-7e52-4a0d-9e6e-0a1b2c3d4e5f",
  "memberCount": 3,
  "message": "Registration received. The verification code is being sent to all members."
}
```

The plaintext verification code is never returned in the response or placed in a URL. Registration errors use Problem Details `code` values: `VALIDATION_FAILED` (400), `TEAM_SIZE_INVALID` (400), `TEAM_NAME_TAKEN` (409), and `EMAIL_ALREADY_REGISTERED` (409). Email delivery is committed asynchronously with retries, so the `201` response confirms registration rather than confirmed delivery.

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
  }
}
```

On success, the response sets the opaque `PARTICIPANT_SESSION` cookie (`HttpOnly`, `SameSite=Lax`, `Secure` when configured; default lifetime `30d`). The database stores only the SHA-256 hash of the session token. The six-digit code is never stored as a session token. Each successful verification creates an independent session, so multiple devices can be active simultaneously. Invalid codes return `401 INVALID_TEAM_CODE`; attempts are rate-limited per IP and return `429 RATE_LIMITED`. Invalid code format returns `400 VALIDATION_FAILED`.

Logout revokes the current `participant_sessions` row and clears the cookie. A participant cookie cannot access admin endpoints; admin sessions cannot access participant endpoints.

## Participant submissions

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/participant/phases/{phaseCode}/submissions` | Participant | Own submission versions for a phase |
| POST | `/api/v1/participant/phases/{phaseCode}/submissions` | Participant | Submit deliverables for an unlocked phase |

Phase 2 submission uses multipart form data with a PDF part and a JSON `links` part:

```json
{
  "BMC_CANVA": "https://canva.com/...",
  "IMPLEMENTATION": { "kind": "GITHUB", "url": "https://github.com/..." },
  "GRAPHIC_CHARTER": "https://...",
  "MARKETING_PLAN": "https://...",
  "INSTAGRAM": "https://instagram.com/..."
}
```

Rules enforced by the backend:

- Phase must be unlocked for the session's team.
- `PROBLEM` requires a PDF; `IDEATE_BUILD` requires a PDF plus all five named links; `PITCH` requires the Pitch Deck upload.
- A new version is allowed only when there is no prior submission or the latest version was `REJECTED` with `resubmission_allowed = true`.
- Participants cannot set status, score, reviewer, or approval state.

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

Member add/edit accepts `fullName`, `email`, and optional `university`:

```json
{ "fullName": "Toad", "email": "toad@example.com", "university": "Uni" }
```

The backend trims names, lowercases emails, and treats blank `university` as `null`. Member emails remain globally unique case-insensitively. Adding a sixth member returns `409 TEAM_MEMBER_LIMIT_REACHED`; removing a member when three remain returns `409 TEAM_MEMBER_MINIMUM_REQUIRED`. Member additions and edits do not issue or resend the team verification code. Team/member mutations lock the team row and write audit records in the same transaction.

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
| GET | `/api/v1/admin/submissions/{submissionId}` | Admin | Detail, files, links, review history |
| GET | `/api/v1/admin/submissions/{submissionId}/files/{fileId}/download-url` | Admin | Short-lived signed download URL |
| POST | `/api/v1/admin/submissions/{submissionId}/reviews` | Admin | Approve or reject |

Review request:

```json
{
  "decision": "REJECTED",
  "rejectionNote": "Missing Instagram video.",
  "resubmissionAllowed": true
}
```

Approval never unlocks a phase. Resubmission permission is set on rejection and recorded in the audit log.

## Scoring

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/teams/{teamId}/scores` | Admin | Phase scores and total for a team |
| PUT | `/api/v1/admin/teams/{teamId}/phases/{phaseCode}/score` | Admin | Enter/update a phase score |
| GET | `/api/v1/admin/scores` | Admin | Score overview for all teams |

Score request:

```json
{ "score": 17.5 }
```

Maximums are 20 / 20 / 60. An unscored phase is returned as `{ "scored": false, "score": null, "maxScore": 20 }`; the total is marked incomplete until all phases are scored.

## Dashboard

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/dashboard` | Admin | Aggregate teams, access, submissions, and scores |

The dashboard supports ETag/If-None-Match and is polled by the admin frontend. Event-wide closure is explicitly out of scope.
