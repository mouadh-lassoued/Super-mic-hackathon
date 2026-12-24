# Milestone 9 — Text + link submissions (PDFs removed)

Owner decision 2026-12-22: **submissions no longer accept PDFs — only structured text blocks and links.**
Applied in place to the v1 contract before launch (no submissions existed, nothing shipped). The
team-facing API reference PDF (`docs/api-reference.pdf`) is regenerated from this contract.

## Confirmed decisions (owner, 2026-12-22)

- **Text model:** structured blocks mirroring the requirement questions — 6 for PROBLEM, 4 for
  IDEATE_BUILD, 1 free-text pitch block for PITCH (no invented rubric).
- **Links:** the five named IDEATE_BUILD links stay required and unchanged; PROBLEM and PITCH accept
  optional labeled generic links (max 10).
- **Legacy files:** none existed — the entire file-storage machinery is removed, not kept dormant.
- **Contract:** v1 changed in place; teams must re-validate against the regenerated reference PDF.
- Content-level rules (4-line pitch, exactly 3 SDGs, etc.) remain **manual review**, as previously
  decided; the backend enforces structure only (required, non-blank, length caps, URL syntax).

## Contract

`POST /api/v1/participant/phases/{phaseCode}/submissions` — `application/json` (was multipart):

```json
{
  "texts": { "<BLOCK_KEY>": "…" },
  "links": { "BMC_CANVA": "…", "IMPLEMENTATION": { "kind": "GITHUB", "url": "…" }, "GRAPHIC_CHARTER": "…", "MARKETING_PLAN": "…", "INSTAGRAM": "…" },
  "genericLinks": [{ "label": "Deck", "url": "https://…" }]
}
```

- Block keys (UPPER_SNAKE, consistent with `LinkType`/`PhaseCode`):
  - PROBLEM: `PROBLEM`, `REFRAMED_QUESTION`, `OPTIMAL_IMPACT`, `POSSIBLE_SOLUTIONS`, `CONTEXT_CONSTRAINTS`, `PITCH`.
  - IDEATE_BUILD: `MVP`, `SDG_INTERSECTION`, `WRITTEN_PITCH`, `FEASIBILITY_TIMELINE`.
  - PITCH: `PITCH`.
- All blocks required per phase; trimmed; non-blank; ≤ 10 000 characters; unknown keys rejected
  (`400 TEXTS_INVALID` with `errors` array).
- `links` only for IDEATE_BUILD (all five required, validation unchanged, `400 LINKS_INVALID`);
  sending it for other phases is rejected.
- `genericLinks` only for PROBLEM/PITCH; optional; ≤ 10; label optional ≤ 100 chars; URL required,
  `http`/`https` syntax, ≤ 2048 chars; order preserved (`400 GENERIC_LINKS_INVALID`). URLs are never fetched.
- Responses (`POST` 201, participant `GET` list, admin detail) replace `files` with `texts`
  (block key → content, phase order) and add `genericLinks`. Versioning, resubmission gating,
  review workflow, scoring, audit, CSRF, sessions, and rate limiting are unchanged.
- Removed endpoints: `GET /api/v1/admin/submissions/{id}/files/{fileId}/download-url` and
  `GET /api/v1/files/local/{token}`. Removed error codes: `FILE_INVALID`, `FILE_TOO_LARGE`,
  `FILE_NOT_FOUND`, `STORAGE_ERROR`.

## Database (V4__text_submissions.sql)

- `DROP TABLE submission_files`.
- New `submission_texts` (`block_key` CHECK over the 10 keys, `content` 1–10 000 chars,
  unique per submission+block).
- New `submission_generic_links` (`label` ≤ 100 nullable, `url` ≤ 2048, `position` unique per
  submission).
- `submission_links` unchanged.

## Removed code

- `storage` package (FileStorage, LocalFileStorage, SupabaseFileStorage, StorageConfig,
  LocalFileDownloadController, StorageException), `StorageProperties`, `FileRole`,
  `SubmissionFile`, `SubmissionFileRepository`, `SubmissionFileSummary`, `DownloadUrlResponse`.
- `app.storage` + servlet multipart config; `STORAGE_*`, `SUPABASE_PROJECT_URL`,
  `SUPABASE_SERVICE_ROLE_KEY`, `SUPABASE_STORAGE_*` env vars; the `/api/v1/files/local/**`
  security rule; file cleanup in team deletion (texts/generic links cascade instead).
- Supabase is now **PostgreSQL only** — no Storage bucket or service-role key to provision.

## Frontends

- **Admin:** submission detail renders labeled text blocks + named/generic links; download UI removed.
- **Participant shell:** per-phase textareas labeled with the French requirement questions, the
  unchanged five-link form for IDEATE_BUILD, and an add/remove generic-link list for PROBLEM/PITCH;
  history shows text blocks and links. JSON submission via the per-app API layer.

## Verification

- Backend: 72 Testcontainers tests pass (submission suite rewritten for JSON: block validation,
  per-phase link rules, generic-link validation, resubmission, review, admin detail, concurrency, CSRF).
- Admin: 22 tests pass; participant: 19 tests pass; both apps typecheck and build.
- Team deletion cascade covers `submission_texts` and `submission_generic_links`.

## Follow-ups

- (Superseded 2026-12-25: the PDF was removed; send `docs/api-reference.md` instead.) Send the regenerated `docs/api-reference.pdf` to the partner teams for re-validation (the previous
  PDF described the PDF-upload contract and is obsolete).
- Deployment proceeds per `docs/runbooks/deployment.md` (storage steps removed).
