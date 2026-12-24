# Super Mario Hackathon Platform — API Reference v1

**Contract frozen as of Milestone 9 (2026-12-22). Document updated 2026-12-25.**

This is the integration contract for every platform consuming the Super Mario Hackathon backend: the participant experience (including the 3D world built by partner teams) and the admin platform. The backend is a single Spring Boot service and the only component that touches the database and the email provider.

> **Stability guarantee.** The contract below is frozen for external consumers. Future changes will be **additive only** (new endpoints or new optional fields); existing paths, request shapes, response shapes, and error codes will not change without explicit coordination.
>
> **M9 breaking change (pre-launch, already applied):** submissions are now **structured text blocks + links**. PDF uploads, the storage layer, and all file/download endpoints were removed **before any production data existed**. If you integrated against an older document, section 6 is the part that changed.
>
> **Member phone (M9b, owner decision 2026-12-25, breaking for registration clients):** `phone` is now **required** for every member in `POST /registration/teams` and in admin member add/edit. Requests without it return `400 VALIDATION_FAILED`. See sections 4 and 8.

**Audience**

- Participant / 3D-world teams: sections 3, 5, 6, and 12.
- Admin platform team: sections 4 and 7–11.
- Registration integrations: section 4 (the experimental registration frontend was removed in M9; the registration **API remains**).

---

## 1. Conventions

| Item | Value |
|---|---|
| Base URL (dev) | `http://localhost:8080` |
| Base URL (production) | `https://api.<event-domain>` — one parent domain for all apps (same-site), TLS via Caddy |
| Path prefix | `/api/v1` |
| Content type | `application/json` (UTF-8) everywhere — **no multipart endpoints exist** |
| Timestamps | ISO-8601 UTC, e.g. `2026-12-24T10:00:00Z` |
| Identifiers | UUID v4 strings |
| Auth transport | HttpOnly session cookies + CSRF header (no bearer tokens) |
| CORS | Exact allowlisted origins; requests must use `credentials: "include"` |

### Pagination envelope

All list endpoints return the same envelope. `page` is 0-based; `size` defaults to 20, maximum 100.

```json
{ "items": [], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3 }
```

### Errors: RFC 9457 Problem Details

Every error is `application/problem+json` with a stable machine-readable `code`. Handle codes, not HTTP status alone.

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Team name is already registered",
  "instance": "/api/v1/registration/teams",
  "code": "TEAM_NAME_TAKEN"
}
```

Validation errors add an `errors` array of `{ field, message }`. Bulk-unlock mismatches add `currentAffectedCount` and `phaseCode`. Full catalog: section 13.

### Rate limits (per client IP unless noted)

| Endpoint | Default limit | Exceeded |
|---|---|---|
| `POST /registration/teams` | 10 attempts / 5 min | `429 RATE_LIMITED` |
| `POST /admin/auth/login` | 10 failures / 5 min per IP **and** per account | `429 RATE_LIMITED` |
| `POST /participant/auth/verify` | 100 failures / 5 min per IP | `429 RATE_LIMITED` |

Limits are configurable server-side. Behind the production proxy the real client IP is resolved from forwarded headers; clients cannot influence it.

---

## 2. Authentication, sessions, and CSRF

### Cookies

| Cookie | Set by | Lifetime | Attributes |
|---|---|---|---|
| `PARTICIPANT_SESSION` | `POST /participant/auth/verify` | 30 days (default) | HttpOnly, SameSite=Lax, Secure in production |
| `ADMIN_SESSION` | `POST /admin/auth/login` | 12 hours (Spring Session JDBC) | HttpOnly, SameSite=Lax, Secure in production |
| `XSRF-TOKEN` | `GET /auth/csrf` | Session | Readable by JS (not HttpOnly), SameSite=Lax |

All apps live under one parent domain (same-site), so Lax cookies are sent on cross-origin fetches with `credentials: "include"`. Each participant device gets its own independent session; the same team code can be verified on many devices. Admins can revoke participant sessions per device.

### CSRF bootstrap (required for every cookie-authenticated mutation)

1. `GET /api/v1/auth/csrf` with `credentials: "include"` → `{ "headerName": "X-XSRF-TOKEN", "token": "..." }`; the `XSRF-TOKEN` cookie is set/refreshed.
2. Send the token as the `X-XSRF-TOKEN` header on every POST/PUT/PATCH/DELETE that uses a session cookie.
3. On `403` with code `FORBIDDEN`, re-fetch the token and retry once (it may be stale).

**CSRF-exempt:** `GET /auth/csrf`, `POST /registration/teams`, `POST /participant/auth/verify`, `POST /admin/auth/login`, and all GETs.

### Authorization model

- `/api/v1/participant/**` requires a valid participant session (`ROLE_PARTICIPANT`). The team is **always derived from the session**; no participant endpoint accepts a client-supplied team id.
- `/api/v1/admin/**` requires an admin session (`ROLE_ADMIN`). All admins have equal permissions (including jury accounts); there are no sub-roles.
- Everything else is denied by default. Unauthenticated → `401 UNAUTHENTICATED`; wrong role or missing CSRF → `403 FORBIDDEN`.

---

## 3. Health

| Method | Path | Auth |
|---|---|---|
| GET | `/api/v1/health` | Public |
| GET | `/actuator/health` | Public |

---

## 4. Registration

### `POST /api/v1/registration/teams` — public (CSRF-exempt), rate-limited

Registers a whole team in one atomic transaction. One member performs it; every member receives the same six-digit verification code by email (async dispatch with retries). The code is never returned in any response or URL.

**Request**

```json
{
  "name": "Team Mushroom",
  "members": [
    { "fullName": "Mario Rossi",   "email": "mario@example.com", "university": "Uni", "phone": "+216 20 123 456" },
    { "fullName": "Luigi Bianchi", "email": "luigi@example.com", "phone": "+216 20 123 457" },
    { "fullName": "Peach Moreau",  "email": "peach@example.com", "phone": "+216 20 123 458" }
  ]
}
```

| Rule | Detail |
|---|---|
| Team size | 3–5 members (`400 TEAM_SIZE_INVALID` / `VALIDATION_FAILED`) |
| Team name | Required, ≤ 120 chars, unique case-insensitively (`409 TEAM_NAME_TAKEN`) |
| Member email | Required, valid syntax, ≤ 320 chars, globally unique case-insensitively (`409 EMAIL_ALREADY_REGISTERED`) |
| fullName / university | Required ≤ 200 chars / optional ≤ 200 chars; server trims and lowercases emails |
| phone | **Required**, ≤ 30 chars; trimmed; missing or blank → `400 VALIDATION_FAILED`; no format restriction (international formats vary) |
| No self-service edits | After registration only admins can change team details |

**Response 201**

```json
{
  "teamId": "7f1c8c30-6b5e-4c2a-9d1f-0e8a7b6c5d4e",
  "memberCount": 3,
  "message": "Registration received. The verification code is being sent to all members."
}
```

A `201` confirms registration, not email delivery. Delivery failures are retried automatically; admins can resend/regenerate the code (section 8).

---

## 5. Participant authentication and state

### `POST /api/v1/participant/auth/verify` — public (CSRF-exempt), rate-limited

Exchanges the six-digit team code for a device session. Request: `{ "code": "042817" }`. On success sets `PARTICIPANT_SESSION` and returns the same body as `GET /participant/me`. Errors: `400 VALIDATION_FAILED` (6 digits required), `401 INVALID_TEAM_CODE`, `429 RATE_LIMITED`.

### `GET /api/v1/participant/me` — participant session

Current team, phase access, and latest submission state. Designed for polling (~10 s) and on window focus. `401` when the session is missing, expired, revoked, or the team was deleted.

**Response 200 (verify and me)**

```json
{
  "team": { "id": "7f1c8c30-...", "name": "Team Mushroom" },
  "phases": {
    "PROBLEM":      { "unlocked": true },
    "IDEATE_BUILD": { "unlocked": false },
    "PITCH":        { "unlocked": false }
  },
  "submissions": {
    "PROBLEM": {
      "versionNumber": 2,
      "status": "REJECTED",
      "rejectionNote": "Add more context.",
      "resubmissionAllowed": true,
      "submittedAt": "2026-12-24T10:00:00Z"
    },
    "IDEATE_BUILD": null,
    "PITCH": null
  }
}
```

`submissions` is `null` per phase until the team submits; review fields are `null` while `PENDING_REVIEW`. Phase visibility must come from this endpoint — the backend enforces locks regardless of what the UI shows.

### `POST /api/v1/participant/auth/logout` — participant session + CSRF

Revokes only the current device session. `204`. Other devices of the same team stay signed in.

---

## 6. Participant submissions (M9 contract)

Submissions are **structured text blocks plus links**, submitted as JSON. There are no file uploads.

| Method | Path | Auth |
|---|---|---|
| GET | `/api/v1/participant/phases/{phaseCode}/submissions` | Participant session |
| POST | `/api/v1/participant/phases/{phaseCode}/submissions` | Participant session + CSRF, `application/json` |

`phaseCode`: `PROBLEM` | `IDEATE_BUILD` | `PITCH`. `REGISTER` → `400 PHASE_NOT_CONTROLLABLE`; unknown → `400 INVALID_PHASE`. Only the session team's data is ever returned.

### Request body

```json
{
  "texts": { "BLOCK_KEY": "content", "...": "..." },
  "links": { "...": "IDEATE_BUILD only — see below" },
  "genericLinks": [{ "label": "Optional label", "url": "https://..." }]
}
```

### Text blocks per phase (all required)

| Phase | Required block keys (UPPER_SNAKE) |
|---|---|
| `PROBLEM` | `PROBLEM`, `REFRAMED_QUESTION`, `OPTIMAL_IMPACT`, `POSSIBLE_SOLUTIONS`, `CONTEXT_CONSTRAINTS`, `PITCH` |
| `IDEATE_BUILD` | `MVP`, `SDG_INTERSECTION`, `WRITTEN_PITCH`, `FEASIBILITY_TIMELINE` |
| `PITCH` | `PITCH` |

Rules (violations → `400 TEXTS_INVALID` with an `errors` array):

- Every block for the phase is required; values are trimmed and must be non-blank.
- Each block ≤ **10 000 characters**.
- Unknown block keys are rejected.
- Content rules (e.g. pitch ≤ 4 lines, quantified impact) are **judged by human reviewers**, not machine-validated.

Block meanings (deliverable wording):

- `PROBLEM` — the core problem; `REFRAMED_QUESTION` — problem reframed as a question; `OPTIMAL_IMPACT` — optimal expected impact; `POSSIBLE_SOLUTIONS` — possible solutions; `CONTEXT_CONSTRAINTS` — context and constraints; `PITCH` — the pitch (≤ 4 lines expected).
- `MVP` — minimal solution deliverable in 24 h with no budget; `SDG_INTERSECTION` — intersection of 3 SDGs and why; `WRITTEN_PITCH` — written pitch (problem, solution, added value); `FEASIBILITY_TIMELINE` — realism and average time to turn the idea into a startup.

### Named links — `IDEATE_BUILD` only

```json
{
  "BMC_CANVA": "https://canva.com/design/.../view",
  "IMPLEMENTATION": { "kind": "GITHUB", "url": "https://github.com/team/project" },
  "GRAPHIC_CHARTER": "https://...",
  "MARKETING_PLAN": "https://...",
  "INSTAGRAM": "https://instagram.com/team"
}
```

- All five keys required; unknown keys rejected; `IMPLEMENTATION.kind`: `GITHUB` | `VIDEO`.
- URLs: valid `http`/`https` syntax with host, ≤ 2048 chars. The backend **never fetches** submitted URLs (SSRF guardrail); accessibility/permissions are checked by human reviewers.
- Sending `links` for `PROBLEM` or `PITCH` → `400 LINKS_INVALID`. Missing/invalid links for `IDEATE_BUILD` → `400 LINKS_INVALID` with `errors`.

### Generic links — `PROBLEM` and `PITCH` only (optional)

- At most **10** entries; each `{ "label": string|null, "url": string }`.
- `label` optional, ≤ 100 chars (blank → null); `url` required, same URL syntax rules.
- Order is preserved (stored by position).
- Sending `genericLinks` for `IDEATE_BUILD`, too many entries, or invalid label/url → `400 GENERIC_LINKS_INVALID` with `errors`.

### Versioning and resubmission

- First submission → version 1, status `PENDING_REVIEW`.
- A new version is allowed **only** when the latest version is `REJECTED` with `resubmissionAllowed: true`; otherwise `409 RESUBMISSION_NOT_ALLOWED` (includes `PENDING_REVIEW` and `APPROVED` latest versions).
- Locked phase → `403 PHASE_LOCKED`.
- Participants cannot set status, score, reviewer, or approval state. Submission + texts + links commit atomically under a team row lock.

### Response (GET array item / POST 201)

```json
{
  "id": "9a2d...",
  "phaseCode": "PROBLEM",
  "versionNumber": 1,
  "status": "PENDING_REVIEW",
  "submittedAt": "2026-12-24T10:00:00Z",
  "texts": {
    "PROBLEM": "...",
    "REFRAMED_QUESTION": "...",
    "OPTIMAL_IMPACT": "...",
    "POSSIBLE_SOLUTIONS": "...",
    "CONTEXT_CONSTRAINTS": "...",
    "PITCH": "..."
  },
  "links": [],
  "genericLinks": [{ "label": "Deck", "url": "https://..." }],
  "review": null
}
```

`GET` returns versions newest first. Once reviewed, `review = { decision, rejectionNote, resubmissionAllowed, reviewedByAdminId, reviewedAt }`. `texts` is ordered by the phase's block order; `genericLinks` by position.

### Example: PROBLEM submission

```bash
curl -b participant.jar -X POST \
  "$BASE/api/v1/participant/phases/PROBLEM/submissions" \
  -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $CSRF" \
  -d '{
    "texts": {
      "PROBLEM": "Students struggle to ...",
      "REFRAMED_QUESTION": "How might we ...?",
      "OPTIMAL_IMPACT": "Reduce revision time by 30% ...",
      "POSSIBLE_SOLUTIONS": "1) ... 2) ... 3) ...",
      "CONTEXT_CONSTRAINTS": "24 hours, zero budget ...",
      "PITCH": "Four lines maximum ..."
    },
    "genericLinks": [{ "label": "Mockups", "url": "https://..." }]
  }'
```

---

## 7. Admin authentication

| Method | Path | Auth |
|---|---|---|
| POST | `/api/v1/admin/auth/login` | Public (CSRF-exempt), rate-limited per IP and account |
| GET | `/api/v1/admin/auth/me` | Admin session |
| POST | `/api/v1/admin/auth/logout` | Admin session + CSRF |

Login request: `{ "email": "...", "password": "..." }` → sets `ADMIN_SESSION` (12 h). Response 200:

```json
{ "id": "3f1c8c30-...", "email": "organizer@example.com", "displayName": "Fedi" }
```

Errors: `400 VALIDATION_FAILED`, `401 INVALID_CREDENTIALS` (also for deactivated accounts), `429 RATE_LIMITED`. `me` returns the same identity; `logout` → `204`. Accounts are provisioned internally (seed runbook); there is no public signup or admin-management API.

---

## 8. Admin teams, members, and codes

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/teams` | Admin | Search (`q` matches team name, member name, member email), paginated, ordered by lowercased name |
| GET | `/api/v1/admin/teams/{teamId}` | Admin | Detail |
| PATCH | `/api/v1/admin/teams/{teamId}` | Admin + CSRF | Rename |
| DELETE | `/api/v1/admin/teams/{teamId}` | Admin + CSRF | Permanent full-cascade deletion |
| POST | `/api/v1/admin/teams/{teamId}/code/resend` | Admin + CSRF | Resend or regenerate the team code |
| POST | `/api/v1/admin/teams/{teamId}/members` | Admin + CSRF | Add member (max 5) |
| PATCH | `/api/v1/admin/teams/{teamId}/members/{memberId}` | Admin + CSRF | Edit member |
| DELETE | `/api/v1/admin/teams/{teamId}/members/{memberId}` | Admin + CSRF | Remove member (min 3) |

**Team summary item**

```json
{
  "id": "7f1c8c30-...", "name": "Team Mushroom", "memberCount": 3,
  "phases": { "PROBLEM": true, "IDEATE_BUILD": false, "PITCH": false },
  "activeParticipantSessionCount": 2,
  "createdAt": "2026-12-20T09:00:00Z", "updatedAt": "2026-12-24T08:00:00Z"
}
```

**Detail** adds `members[]` (`id, fullName, email, university, phone, createdAt, updatedAt`) and `phases[]` (`phaseCode, unlocked, unlockedAt, updatedByAdminId, updatedAt`). `404 TEAM_NOT_FOUND`.

**Rename** — `{ "name": "New Name" }` (≤ 120 chars, unique case-insensitively) → detail object; `409 TEAM_NAME_TAKEN`; audited `TEAM_UPDATED`.

**Delete** — `204`. Permanently removes members, phase access, participant sessions, email deliveries, scores, and **all submissions with their texts and links**. Writes a `TEAM_DELETED` audit snapshot (name, members, phase states, submission count). Deleted teams' participant cookies stop working immediately. UI must confirm explicitly.

**Code resend** — response 200:

```json
{ "teamId": "7f1c8c30-...", "codeGeneration": 2, "regenerated": true, "queuedDeliveryCount": 3 }
```

- Delivery incomplete (ciphertext retained): failed/pending deliveries requeued; members added after registration get a delivery; code unchanged (`regenerated: false`).
- Fully delivered (ciphertext cleared): a **new code** is generated, generation bumps, the **old code stops verifying**, all current members receive the new code (`regenerated: true`).
- `SENT` deliveries are never repeated. Existing participant sessions remain valid in both cases. Audited `CODE_RESENT` / `CODE_REGENERATED` (never the code itself).

**Members** — add/edit payload `{ fullName, email, university?, phone }` (`phone` required, ≤ 30 chars, trimmed; missing or blank → `400 VALIDATION_FAILED`; edits take the full object, so always send `phone`; in responses `phone` is `null` only for members registered before it existed). Add → `201` member object; 6th member → `409 TEAM_MEMBER_LIMIT_REACHED`; duplicate email → `409 EMAIL_ALREADY_REGISTERED`; remove below 3 → `409 TEAM_MEMBER_MINIMUM_REQUIRED` (no exception flow); unknown member → `404 MEMBER_NOT_FOUND`. Added members do **not** automatically receive the code (use code/resend). All member mutations lock the team row and are audited (`MEMBER_ADDED` / `MEMBER_UPDATED` / `MEMBER_REMOVED`, snapshots include `phone`).

---

## 9. Admin phases and access

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/phases` | Admin | Phase metadata |
| GET | `/api/v1/admin/teams/{teamId}/phase-access` | Admin | Per-team access states |
| PUT | `/api/v1/admin/teams/{teamId}/phases/{phaseCode}/access` | Admin + CSRF | Lock/unlock one phase |
| POST | `/api/v1/admin/phases/{phaseCode}/access/bulk-unlock` | Admin + CSRF | Unlock one phase for many teams |

**Phase metadata**

```json
[
  { "code": "REGISTER",     "label": "REGISTER",      "maxScore": null, "controllable": false, "sortOrder": 1 },
  { "code": "PROBLEM",      "label": "PROBLÉMATIQUE", "maxScore": 20,   "controllable": true,  "sortOrder": 2 },
  { "code": "IDEATE_BUILD", "label": "IDÉATION, MVP ET IMPLÉMENTATION", "maxScore": 20, "controllable": true, "sortOrder": 3 },
  { "code": "PITCH",        "label": "PITCH",         "maxScore": 60,   "controllable": true,  "sortOrder": 4 }
]
```

**Single access** — `{ "unlocked": true|false }` → `{ phaseCode, unlocked, unlockedAt, updatedByAdminId, updatedAt }`. Any order; no deadlines or automatic locking. `REGISTER` immutable → `400 PHASE_NOT_CONTROLLABLE`. Idempotent (no audit when unchanged). Audited `PHASE_UNLOCKED` / `PHASE_LOCKED`.

**Bulk unlock** — exactly one scope:

```json
{ "allTeams": true, "expectedAffectedCount": 12 }
```
```json
{ "teamIds": ["7f1c8c30-..."], "expectedAffectedCount": 3 }
```

- `expectedAffectedCount` must equal the number of teams actually transitioning locked → unlocked; already-unlocked teams are skipped silently.
- Mismatch → `409 BULK_COUNT_MISMATCH` with `currentAffectedCount` and `phaseCode`; **nothing changes**. Re-confirm with the updated count.
- Invalid scope → `400 BULK_SCOPE_INVALID` / `VALIDATION_FAILED`.

Response 200: `{ "phaseCode": "PROBLEM", "allTeams": true, "affectedCount": 12, "affectedTeamIds": ["..."] }`. Audited `PHASE_BULK_UNLOCKED` + per-team entries; zero affected → no audit.

---

## 10. Admin participant sessions

| Method | Path | Auth |
|---|---|---|
| GET | `/api/v1/admin/teams/{teamId}/sessions` | Admin |
| DELETE | `/api/v1/admin/teams/{teamId}/sessions/{sessionId}` | Admin + CSRF |

```json
[{
  "id": "5b8e...",
  "createdAt": "2026-12-24T09:00:00Z",
  "lastSeenAt": "2026-12-24T10:05:00Z",
  "expiresAt": "2027-01-23T09:00:00Z",
  "revokedAt": null,
  "active": true
}]
```

Revoke returns the session with `revokedAt` set (immediate effect on that device's next request); `404 SESSION_NOT_FOUND`; audited.

---

## 11. Admin submissions and reviews

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/v1/admin/submissions` | Admin | Filter + paginate |
| GET | `/api/v1/admin/submissions/{submissionId}` | Admin | Detail + version history |
| POST | `/api/v1/admin/submissions/{submissionId}/reviews` | Admin + CSRF | Approve / reject |

**List** — optional filters `phase`, `status` (`PENDING_REVIEW|APPROVED|REJECTED`), `teamId`, `resubmissionAllowed` (matches the review flag), `page`, `size`. Ordered `submittedAt` desc, then id. Item:

```json
{
  "id": "9a2d...", "teamId": "7f1c8c30-...", "teamName": "Team Mushroom",
  "phaseCode": "PROBLEM", "versionNumber": 1, "status": "PENDING_REVIEW",
  "submittedAt": "2026-12-24T10:00:00Z",
  "resubmissionAllowed": null, "reviewedAt": null
}
```

**Detail** — `id`, `team { id, name }`, `phaseCode`, `versionNumber`, `status`, `submittedAt`, `texts` (block key → content, phase order), `links`, `genericLinks`, `review`, and `versions[]` — every version of the same team/phase with its own review summary. History is never overwritten. `404 SUBMISSION_NOT_FOUND`.

**Review** — request:

```json
{ "decision": "REJECTED", "rejectionNote": "Missing Instagram video.", "resubmissionAllowed": true }
```

- `decision`: `APPROVED` | `REJECTED`. `APPROVED` must **not** carry a note or resubmission flag (`400 VALIDATION_FAILED`).
- Only `PENDING_REVIEW` submissions; one immutable review per version (`409 SUBMISSION_NOT_PENDING` otherwise).
- Approval **never** unlocks a phase. Resubmission permission is granted only at rejection time.
- Audited `SUBMISSION_APPROVED` / `SUBMISSION_REJECTED` with old/new status, note, flag, team/phase/version metadata.

Response 201:

```json
{
  "id": "e71c...", "submissionId": "9a2d...", "decision": "REJECTED",
  "rejectionNote": "Missing Instagram video.", "resubmissionAllowed": true,
  "reviewedByAdminId": "3f1c8c30-...", "reviewedAt": "2026-12-24T11:00:00Z"
}
```

> There are **no file or download endpoints** anymore (removed in M9). Submitted links are opened directly by reviewers (`rel="noopener noreferrer"` in the admin UI).

---

## 12. Scores, dashboard, audit logs

### Scoring

| Method | Path | Auth |
|---|---|---|
| GET | `/api/v1/admin/teams/{teamId}/scores` | Admin |
| PUT | `/api/v1/admin/teams/{teamId}/phases/{phaseCode}/score` | Admin + CSRF |
| GET | `/api/v1/admin/scores` | Admin (paginated overview, ordered by team name) |

PUT request: `{ "score": 17.5 }`. Maxima 20 / 20 / 60 from the phases table; `0 <= score <= max` (`400 SCORE_OUT_OF_RANGE`); at most 2 decimals (`400 VALIDATION_FAILED`); `REGISTER` not scored (`400 PHASE_NOT_CONTROLLABLE`). Scores are independent of approval and phase access. Updates are allowed; every change records `updatedByAdminId` and a `SCORE_ENTERED` / `SCORE_UPDATED` audit with old/new values. Re-entering the identical value is a no-op.

**Team scores response (all three endpoints)**

```json
{
  "teamId": "7f1c8c30-...", "teamName": "Team Mushroom",
  "phases": {
    "PROBLEM": { "phaseCode": "PROBLEM", "scored": true, "score": 17.5, "maxScore": 20,
      "enteredByAdminId": "3f1c...", "updatedByAdminId": "3f1c...",
      "createdAt": "...", "updatedAt": "..." },
    "IDEATE_BUILD": { "phaseCode": "IDEATE_BUILD", "scored": false, "score": null, "maxScore": 20,
      "enteredByAdminId": null, "updatedByAdminId": null, "createdAt": null, "updatedAt": null },
    "PITCH": { "phaseCode": "PITCH", "scored": false, "score": null, "maxScore": 60,
      "enteredByAdminId": null, "updatedByAdminId": null, "createdAt": null, "updatedAt": null }
  },
  "total": { "score": 17.5, "maxScore": 100, "complete": false }
}
```

Unscored is **never a silent zero**: `scored: false`, `score: null`. `total.score` is `null` when nothing is scored; `total.complete` only when all three phases are scored.

### Dashboard

`GET /api/v1/admin/dashboard` — admin; supports **ETag / If-None-Match** (unchanged payload → `304`, no body). Recommended polling ~5 s + on window focus.

```json
{
  "teams": { "totalTeams": 40, "totalMembers": 150 },
  "phaseAccessUnlocked": { "PROBLEM": 12, "IDEATE_BUILD": 8, "PITCH": 3 },
  "submissions": { "pendingReview": 5, "approved": 10, "rejected": 3, "resubmissionAllowed": 2 },
  "scores": { "fullyScoredTeams": 4, "averageTotal": 55.25 },
  "sessions": { "activeParticipantSessions": 61 }
}
```

`averageTotal` averages fully scored teams only (`null` when none).

### Audit logs

`GET /api/v1/admin/audit-logs` — every admin can read. Filters: `action`, `entityType`, `entityId`, `actorAdminId`, `page`, `size`. Newest first.

```json
{
  "id": 123, "actorAdminId": "3f1c8c30-...",
  "action": "SCORE_UPDATED", "entityType": "PHASE_SCORE", "entityId": "7f1c...:PROBLEM",
  "oldValue": { "score": 10, "maxScore": 20 },
  "newValue": { "score": 12.5, "maxScore": 20 },
  "metadata": { "teamId": "7f1c...", "phaseCode": "PROBLEM" },
  "createdAt": "2026-12-24T11:30:00Z"
}
```

Actions: `TEAM_UPDATED`, `TEAM_DELETED`, `CODE_RESENT`, `CODE_REGENERATED`, `MEMBER_ADDED`, `MEMBER_UPDATED`, `MEMBER_REMOVED`, `PHASE_UNLOCKED`, `PHASE_LOCKED`, `PHASE_BULK_UNLOCKED`, `SUBMISSION_APPROVED`, `SUBMISSION_REJECTED`, `SCORE_ENTERED`, `SCORE_UPDATED`. Records never contain codes, tokens, passwords, or submission text secrets.

---

## 13. Integration guide for participant platforms

Recommended flow for the 3D-world / participant frontend:

1. **Bootstrap CSRF**: `GET /api/v1/auth/csrf` (`credentials: "include"`); cache the token.
2. **REGISTER room**: `POST /participant/auth/verify` with the six-digit code; the session cookie is set. Store nothing sensitive client-side.
3. **Load state**: `GET /participant/me`; drive room visibility from `phases.*.unlocked`. Poll ~10 s and on window focus; treat `401` as "back to code entry".
4. **Submit in unlocked rooms**: JSON POST (section 6) with the phase's required text blocks; add the five named links for `IDEATE_BUILD`, optional generic links for `PROBLEM`/`PITCH`. Show review feedback from `submissions` / `me`; offer resubmission only when `REJECTED` + `resubmissionAllowed`.
5. **Logout**: `POST /participant/auth/logout` with CSRF.

### fetch example (browser)

```js
const BASE = import.meta.env.VITE_API_BASE_URL // e.g. https://api.<domain>

async function api(path, { method = 'GET', body, csrf } = {}) {
  const headers = {}
  if (csrf) headers['X-XSRF-TOKEN'] = csrf
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const res = await fetch(BASE + path, {
    method, headers, credentials: 'include',
    body: body !== undefined ? JSON.stringify(body) : undefined,
  })
  if (!res.ok) throw await res.json() // Problem Details with .code
  return res.status === 204 ? null : res.json()
}

// PROBLEM submission
await api('/api/v1/participant/phases/PROBLEM/submissions', {
  method: 'POST', csrf: csrfToken,
  body: {
    texts: {
      PROBLEM: '...', REFRAMED_QUESTION: '...', OPTIMAL_IMPACT: '...',
      POSSIBLE_SOLUTIONS: '...', CONTEXT_CONSTRAINTS: '...', PITCH: '...',
    },
    genericLinks: [{ label: 'Mockups', url: 'https://...' }],
  },
})
```

### Hard rules for integrators

- Never embed backend secrets (DB credentials, Resend key, code pepper/encryption key) in any frontend.
- Never connect directly to PostgreSQL from the browser; the backend is the only data path.
- Frontend visibility is UX, not security: the backend enforces every lock, limit, and ownership rule.
- Handle error codes (section 14), show Problem Details `detail` messages, retry CSRF once on `403 FORBIDDEN`.
- Submitted URLs are never fetched by the backend; do not assume link content was validated.

Reference implementation: the participant app in this repository exposes `src/integration.ts` (API client, session hook, types) as the seam for the 3D presentation layer.

---

## 14. Error code catalog

| Code | HTTP | Meaning |
|---|---|---|
| `VALIDATION_FAILED` | 400 | Bean Validation or request-shape failure (`errors[]` details) |
| `TEAM_SIZE_INVALID` | 400 | Team must contain 3–5 members (service-level backstop) |
| `INVALID_PHASE` | 400 | Unknown phase code |
| `PHASE_NOT_CONTROLLABLE` | 400 | `REGISTER` cannot be unlocked/scored/submitted |
| `BULK_SCOPE_INVALID` | 400 | Bulk unlock scope invalid (both/neither, null ids) |
| `TEXTS_INVALID` | 400 | Missing/blank/oversized text block or unknown block key (`errors[]`) |
| `LINKS_INVALID` | 400 | Missing/invalid named links, or `links` sent outside `IDEATE_BUILD` (`errors[]`) |
| `GENERIC_LINKS_INVALID` | 400 | Too many generic links, invalid label/url, or sent for `IDEATE_BUILD` (`errors[]`) |
| `SCORE_OUT_OF_RANGE` | 400 | Score below 0 or above the phase maximum |
| `UNAUTHENTICATED` | 401 | Missing/invalid/expired/revoked session |
| `INVALID_CREDENTIALS` | 401 | Wrong admin email/password or deactivated account |
| `INVALID_TEAM_CODE` | 401 | Wrong six-digit team code |
| `FORBIDDEN` | 403 | Wrong role, or missing/invalid CSRF token |
| `PHASE_LOCKED` | 403 | Phase locked for the session team |
| `TEAM_NOT_FOUND` | 404 | Unknown team id |
| `MEMBER_NOT_FOUND` | 404 | Unknown member id in team |
| `SESSION_NOT_FOUND` | 404 | Unknown participant session id |
| `SUBMISSION_NOT_FOUND` | 404 | Unknown submission id |
| `TEAM_NAME_TAKEN` | 409 | Team name already registered (case-insensitive) |
| `EMAIL_ALREADY_REGISTERED` | 409 | Member email already registered (case-insensitive) |
| `TEAM_MEMBER_LIMIT_REACHED` | 409 | Adding a 6th member |
| `TEAM_MEMBER_MINIMUM_REQUIRED` | 409 | Removing below 3 members |
| `RESUBMISSION_NOT_ALLOWED` | 409 | Latest submission is not a rejection permitting resubmission |
| `SUBMISSION_NOT_PENDING` | 409 | Submission already reviewed |
| `BULK_COUNT_MISMATCH` | 409 | `expectedAffectedCount` ≠ actual; nothing changed (`currentAffectedCount` returned) |
| `RATE_LIMITED` | 429 | Too many attempts; wait and retry |
| `INTERNAL_ERROR` | 500 | Unexpected server error |

Removed in M9 (no longer part of the contract): `FILE_INVALID`, `FILE_TOO_LARGE`, `FILE_NOT_FOUND`, `STORAGE_ERROR`.

---

## 15. Enums and business rules

### Enums

| Enum | Values |
|---|---|
| Controllable phases | `PROBLEM`, `IDEATE_BUILD`, `PITCH` (`REGISTER` is reference-only) |
| Submission status | `PENDING_REVIEW`, `APPROVED`, `REJECTED` |
| Text blocks | `PROBLEM`, `REFRAMED_QUESTION`, `OPTIMAL_IMPACT`, `POSSIBLE_SOLUTIONS`, `CONTEXT_CONSTRAINTS`, `PITCH`, `MVP`, `SDG_INTERSECTION`, `WRITTEN_PITCH`, `FEASIBILITY_TIMELINE` |
| Link types | `BMC_CANVA`, `IMPLEMENTATION`, `GRAPHIC_CHARTER`, `MARKETING_PLAN`, `INSTAGRAM` |
| Implementation kind | `GITHUB`, `VIDEO` |
| Review decision | `APPROVED`, `REJECTED` |

### Business rules cheat sheet

- Teams: 3–5 members; names and member emails unique case-insensitively; no self-service edits after registration.
- Phases: manual admin control only, any order, no deadlines/auto-lock; `REGISTER` always open.
- Submissions: structured text blocks + links; one open (`PENDING_REVIEW`/`APPROVED`) version per team/phase; resubmission only after a permitted rejection; full history preserved.
- Reviews: one immutable review per version; approval never unlocks phases; scores never affect approval and vice versa. Content quality (pitch length, SDG justification, link permissions) is judged manually.
- Scores: 20/20/60, total /100; unscored ≠ zero; editable with attribution + audit.
- Codes: six digits, emailed to all members; HMAC-hashed at rest; ciphertext cleared after full delivery; resend regenerates when cleared; sessions survive regeneration.
- Event closure is out of scope; the platform runs until organizers stop it.

---

*Generated from the implemented contract (Milestones 1–9b). In-repo sources of truth: `docs/api-contract.md`, `docs/requirements/`, and the Flyway migrations (`V1`–`V5`). Questions: platform owner.*
