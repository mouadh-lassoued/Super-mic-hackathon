# Milestone 5 — Submissions, Storage, and Review

This document records the Milestone 5 implementation of the Super Mario Hackathon backend.

## Scope

Milestone 5 adds:

- Participant phase submissions (multipart upload) with backend validation and versioning.
- A storage adapter with a local-filesystem implementation (default for development and tests) and a Supabase Storage implementation activated by environment configuration.
- Admin submission listing with filters, detail with full version/review history, and authorized downloads.
- Admin review workflow: approve/reject, rejection notes, explicit resubmission permission, one immutable review per version.
- Audit records for reviews in the same transaction as the status change.
- Latest submission state and review feedback in participant verify/`/me` responses.
- Integration tests for lock enforcement, validation, resubmission rules, IDOR, concurrency, CSRF, review immutability, audit records, and download authorization.

Still out of scope: scoring, dashboard aggregates, Supabase project provisioning, frontend integration, file retention/deletion, code resend/regeneration, and registration rate limiting.

## Documented technical assumptions

The owner declined pre-implementation clarification and instructed the agent to proceed. The following reversible assumptions were made and are flagged for product confirmation:

1. **Pitch Deck format: PDF only.** All three phases accept PDF uploads. PPTX or other formats can be added later without schema changes (`submission_files.file_role = 'PITCH_DECK'` already exists).
2. **Maximum file size: 20 MB** per file (`STORAGE_MAX_FILE_SIZE`), with servlet multipart limits `STORAGE_MAX_FILE_SIZE` / `STORAGE_MAX_REQUEST_SIZE` (default `21MB`).
3. **Storage adapter:** `STORAGE_PROVIDER=local` (default) stores files under `STORAGE_LOCAL_ROOT_DIR` (default `data/uploads`); `STORAGE_PROVIDER=supabase` uses the Supabase Storage REST API with the service-role key. No Supabase project is required to run or test M5.
4. **Downloads:** the contract's `download-url` endpoint returns a provider-signed URL for Supabase, or a one-time, short-lived, unguessable token URL (`/api/v1/files/local/{token}`) served by the backend for local storage. Local download responses use `Content-Disposition: attachment`, `X-Content-Type-Options: nosniff`, and `Cache-Control: no-store`.
5. **Retention:** no deletion endpoints; submissions and files are preserved (retention policy remains a deferred product decision).

## Database schema

Milestone 5 adds no Flyway migration. It maps the existing `V2__core_schema.sql` tables:

- `submissions` (partial unique index enforces one `PENDING_REVIEW`/`APPROVED` version per team/phase)
- `submission_files`
- `submission_links`
- `submission_reviews` (unique `submission_id` enforces one review per version)

New JPA entities: `Submission`, `SubmissionFile`, `SubmissionLink`, `SubmissionReview` with enums `SubmissionStatus`, `FileRole`, `LinkType`, `ImplementationKind`, `ReviewDecision`. Hibernate remains `ddl-auto: validate`.

## Participant submissions

Endpoints (`ParticipantSubmissionController`, `ParticipantSubmissionService`):

- `GET /api/v1/participant/phases/{phaseCode}/submissions` — own versions, descending, with files metadata, links, and review feedback.
- `POST /api/v1/participant/phases/{phaseCode}/submissions` — multipart `file` part (all phases) plus `links` JSON part (`IDEATE_BUILD` only). Requires participant session and CSRF token.

Behavior:

1. Phase must be controllable (`REGISTER` → `400 PHASE_NOT_CONTROLLABLE`, unknown → `400 INVALID_PHASE`) and unlocked for the session's team (`403 PHASE_LOCKED`). The team is derived exclusively from the session.
2. The team row is locked (`PESSIMISTIC_WRITE`) before checking the latest version, serializing concurrent submissions.
3. A new version is allowed only when there is no prior submission or the latest is `REJECTED` with `resubmission_allowed = true` (`409 RESUBMISSION_NOT_ALLOWED` otherwise; the partial unique index is a database backstop).
4. File validation: non-empty, size ≤ configured maximum (`413 FILE_TOO_LARGE`), `.pdf` extension, declared `application/pdf` content type, and `%PDF-` magic bytes (`400 FILE_INVALID`). Filenames are sanitized to their last path segment and bounded to 255 characters; they are metadata only.
5. `IDEATE_BUILD` links: all five named types required, unknown fields rejected, `http`/`https` syntax with host, ≤ 2048 characters, `IMPLEMENTATION` requires `kind` (`GITHUB`/`VIDEO`) plus `url` (`400 LINKS_INVALID` with an `errors` array). URLs are never fetched.
6. Submission, file metadata (including SHA-256), and links are inserted atomically; the storage key is backend-generated (`teams/{teamId}/{phase}/{submissionId}/{fileRole}-{uuid}.pdf`). The file is stored before commit; a storage failure throws `500 STORAGE_ERROR` and rolls the transaction back. A commit failure after a successful store can leave an orphan object (documented, low-probability; no cleanup job yet).

## Storage adapter

`com.supermariohackathon.storage`:

- `FileStorage` — `store`, `downloadUrl`, `read`, `delete`.
- `LocalFileStorage` — filesystem under a configured root with path-traversal protection; download URLs carry one-time 256-bit tokens with the configured TTL, held in memory (single-instance, like rate limiting).
- `SupabaseFileStorage` — Supabase Storage REST API (`/storage/v1/object/...`, `/object/sign/...`) via `RestClient` with the service-role key; fails startup when selected without credentials.
- `StorageConfig` — selects the implementation from `app.storage.provider`.
- `LocalFileDownloadController` — `GET /api/v1/files/local/{token}` (public, token-gated, one-time) serves local files as attachments.

## Admin submissions and reviews

Endpoints (`AdminSubmissionController`, `AdminSubmissionService`):

- `GET /api/v1/admin/submissions` — optional `phase`, `status`, `teamId`, `resubmissionAllowed` filters (JPA Specifications), pagination (default `20`, max `100`), ordered by `submittedAt` desc then ID; items include team name and review-derived `resubmissionAllowed`/`reviewedAt`.
- `GET /api/v1/admin/submissions/{submissionId}` — detail with team, files, links, review, and `versions` (all versions of the team/phase with their reviews).
- `GET /api/v1/admin/submissions/{submissionId}/files/{fileId}/download-url` — `{ url, expiresAt }`, `Cache-Control: no-store`; file must belong to the submission (`404 FILE_NOT_FOUND`).
- `POST /api/v1/admin/submissions/{submissionId}/reviews` — `201`; locks the submission, requires `PENDING_REVIEW` (`409 SUBMISSION_NOT_PENDING`), `decision` must be `APPROVED`/`REJECTED`; approvals cannot carry a note or resubmission flag (`400 VALIDATION_FAILED`); rejection notes are trimmed (blank → null); one immutable review per version (unique constraint backstop).

Reviews never modify phase access. Audit actions `SUBMISSION_APPROVED` / `SUBMISSION_REJECTED` record old/new status, note, resubmission flag, and team/phase/version metadata in the same transaction. Audit records never contain file contents or storage credentials.

## Participant state

`ParticipantMeResponse` (verify and `/me`) now includes a `submissions` map: `null` per phase without submissions, otherwise latest `{ versionNumber, status, rejectionNote, resubmissionAllowed, submittedAt }`. This is additive; existing `team`/`phases` fields are unchanged.

## Configuration

New environment variables (root `.env.example`, `application.yml`):

- `STORAGE_PROVIDER` (`local` default, or `supabase`)
- `STORAGE_LOCAL_ROOT_DIR` (default `data/uploads`)
- `STORAGE_MAX_FILE_SIZE` (default `20MB`), `STORAGE_MAX_REQUEST_SIZE` (default `21MB`)
- `SUPABASE_PROJECT_URL`, `SUPABASE_SERVICE_ROLE_KEY`, `SUPABASE_STORAGE_BUCKET` (default `submissions`), `SUPABASE_STORAGE_SIGNED_URL_TTL_SECONDS` (default `60s`) — required only when `STORAGE_PROVIDER=supabase`.

Security configuration additionally permits `GET /api/v1/files/local/**` (token-gated local downloads). All submission endpoints remain behind the existing role rules and CSRF protection.

## Tests

`backend/src/test/java/com/supermariohackathon/submission/SubmissionIntegrationTest.java` (14 tests, Testcontainers PostgreSQL 17, local storage in a temporary directory, 1 KB test size cap) covers:

- Successful PROBLEM submission: rows, stored file, generated key, SHA-256, size, session attribution.
- Locked phase, `REGISTER`, and unknown phase rejection.
- File validation: fake PDF content, wrong extension, wrong content type, empty file, oversize (`413`).
- IDEATE_BUILD: missing links part, missing link, invalid URL, missing `IMPLEMENTATION` kind, unknown field, and full success with five links.
- Resubmission rules: pending blocks, rejection without permission blocks, rejection with permission allows version 2; approval blocks; history preserved.
- Review validation: invalid decision, approval with note/flag, double review, unknown submission, audit record content, single review row.
- `/me` submission state and review feedback visibility.
- Team isolation (IDOR): participants list only their own team's submissions; participant cookies cannot access admin endpoints.
- Admin list filters (phase/status/team/resubmissionAllowed) and pagination.
- Admin detail with files, links, and version history.
- Download authorization (admin-only), one-time local token delivery with attachment/nosniff headers, unknown file `404`.
- CSRF and authentication requirements for submission posts.
- Concurrent submissions: exactly one version committed.

Existing Milestone 1–4 tests remain part of the suite unchanged.

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend tests | `cd backend && mvn test` | Passed; 49 tests run, 0 failures, 0 errors |
| Submission integration tests | Testcontainers PostgreSQL 17 + Flyway | 14 passed |
| Backend package | `cd backend && mvn -q package` | Passed; executable JAR built |

Frontends were not modified in Milestone 5.

## Deviations and implementation notes

- PDF-only Pitch Deck and the 20 MB cap are assumptions, not confirmed product policy (see above).
- File storage happens inside the submission transaction after row inserts (consistent with the email dispatch precedent); a commit failure after a successful store can leave an orphan storage object. No retention/cleanup job exists yet.
- Local download tokens and rate limiting are in-memory and per instance; a shared store is needed before horizontal scaling (M8).
- `Specification`-based filtering is used for the admin submission list (first use in the codebase) to keep nullable filters type-safe.
- The local download endpoint is public but gated by unguessable one-time tokens; it is a development/test convenience mirroring signed-URL semantics, not a production storage mechanism.

## Next milestone

Milestone 6 adds scoring (20/20/60 validation, evaluator attribution, audit trail, unscored representation) and admin dashboard aggregates with ETag polling. An admin-readable audit log API/UI was also requested by the owner and can be scheduled alongside M6.
