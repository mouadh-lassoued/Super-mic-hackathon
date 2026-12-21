# Milestone 7 — Frontend Integration

This document records the Milestone 7 implementation of the Super Mario Hackathon frontends.

## Scope

Milestone 7 turns the three placeholder apps into functional interfaces against the Milestone 1–6 backend:

- **Registration**: full team registration form with 3–5 member management, client-side validation mirroring backend rules, success confirmation, and server error surfacing (duplicates, validation).
- **Participant**: functional integration shell — six-digit code verification, persistent session bootstrap, room navigation driven by backend phase state, phase instructions (French deliverable wording preserved), PDF submission with the five Phase 2 links, submission history with review feedback, resubmission gating, logout, and ~10s polling + window-focus refresh.
- **Admin**: login/logout, dashboard with ~5s ETag polling, team search/pagination, team detail (rename, member add/edit/remove with 3–5 enforcement, phase lock/unlock, participant session revocation), bulk unlock with an explicit confirmation dialog stating phase and affected locked-team count (and count-mismatch recovery), submission filters/detail/review/downloads, score entry with maxima and unscored/incomplete totals, and the audit log viewer.
- **Testing**: vitest + Testing Library (jsdom) added to each app; 37 component/unit tests covering validation, auth flows, CSRF handling, submission flows, review payloads, bulk-count logic, and download URL resolution.

The participant 3D world itself remains out of scope (another team). The 3D integration contract is still to be defined by the owner; this milestone provides the functional shell and a documented integration seam.

## Architecture decisions

- **No new runtime dependencies.** Each app stays React + ReactDOM only; navigation is state-based (no router), styling is plain CSS extending the existing scaffold. Test tooling (vitest, jsdom, @testing-library/react, @testing-library/jest-dom) is dev-only.
- **Per-app API layer** (no shared runtime package, per the Milestone 1 decision): `src/api/client.ts` (fetch wrapper with `credentials: 'include'`, Problem Details → `ApiError`, CSRF token fetch/cache with one automatic retry on `403 FORBIDDEN`), `src/api/types.ts` (DTO mirrors), and feature API modules.
- **Participant integration seam**: `participant/src/integration.ts` re-exports the API client, session hook, and types. The 3D team can replace the presentation layer (rooms/world) while importing backend integration from this single module. Room components are keyed by phase so state resets on navigation.
- **Polling**: admin dashboard polls every 5s with `If-None-Match` (304 handled, ETag cached in a ref); participant state polls every 10s and on window focus. Both match the confirmed polling+ETag decision.
- **Bulk unlock safety**: the dialog states the phase and the exact number of currently locked teams affected (computed from selected rows, or from dashboard aggregates for all teams). On `409 BULK_COUNT_MISMATCH` the UI shows the server's `currentAffectedCount`, updates the expected count, and requires re-confirmation. Nothing is unlocked without explicit confirmation.
- **Downloads**: admin fetches `download-url` and opens it in a new tab (`noopener`); relative local-storage URLs are resolved against `VITE_API_BASE_URL`.
- **Authorization UX**: all gating reflects backend state (locked rooms, resubmission eligibility, member limits); the backend remains the enforcement point. Session bootstrap treats `401` as anonymous; other errors keep the last known state.

## App structure

```text
registration/src/
  api/{client,types}.ts        registration API + Problem Details handling
  validation.ts                pure client-side rules (3–5, emails, lengths)
  components/RegistrationForm.tsx
  App.tsx                      form ⇄ success confirmation

participant/src/
  api/{client,types,participant}.ts
  hooks/useParticipantState.ts session bootstrap + 10s/focus polling
  components/{CodeEntry,RoomNav,PhaseRoom}.ts(x)
  integration.ts               documented seam for the 3D team
  App.tsx                      REGISTER room + phase rooms + logout

admin/src/
  api/{client,types,admin}.ts  all admin endpoints + ETag dashboard fetch
  phases.ts                    phase labels + locked-count helper
  components/LoginPage.tsx
  pages/{Dashboard,Teams,TeamDetail,Submissions,SubmissionDetail,Scores,AuditLogs}Page.tsx
  App.tsx                      auth gate + state-based navigation
```

## Testing

Each app: `npm run test` (vitest run), `npm run lint` (oxlint), `npm run build` (tsc -b + vite build).

- `registration`: validation rules (sizes, emails, duplicates, normalization) and form behavior (member limits, empty-form validation, normalized submit payload, server conflict surfacing) — 10 tests.
- `participant`: code entry (digit filtering, success, invalid code, rate limit), phase rooms (locked banner, file requirement, PDF submit, five-link payload, pending/resubmission gating), API client (CSRF injection, one-time retry on CSRF rejection, no retry on `PHASE_LOCKED`, Problem Details parsing) — 14 tests.
- `admin`: login (required fields, success, invalid credentials, rate limit), review form (approve payload, reject with note + resubmission flag, hidden for reviewed submissions), download URL resolution, bulk locked-count helper, API client (CSRF, retry, `BULK_COUNT_MISMATCH` properties) — 13 tests.

## Verification results

| Check | Command | Result |
|---|---|---|
| Registration lint/test/build | `npm run lint && npm run test && npm run build` | Passed; 10 tests; 0 lint warnings |
| Participant lint/test/build | same | Passed; 14 tests; 2 lint warnings (see notes) |
| Admin lint/test/build | same | Passed; 13 tests; 6 lint warnings (see notes) |
| Backend regression | `cd backend && mvn test` | Passed; 60 tests, 0 failures |

## Deviations and implementation notes

- The remaining oxlint warnings are all `react(set-state-in-effect)` on the standard async fetch-on-mount pattern (`useEffect(() => { void load() }, [load])`); state updates happen after `await`, not synchronously. Accepted as idiomatic data fetching without introducing a data-fetching library; 0 lint errors.
- The participant app is a functional shell, not the immersive 3D world. The integration contract with the 3D team is undefined; `integration.ts` is the seam to build against once the owner defines it.
- Admin team filtering on the submissions page uses a team UUID input (the backend filter is `teamId`); a name-based picker can be added later.
- Frontend unit tests mock the API layer; full-journey verification against the live backend is covered by the manual E2E steps in the milestone handover and by the backend integration suite.
- No backend changes were required in Milestone 7.

## Next milestone

Milestone 8 — deployment hardening: production secrets, HTTPS, cross-site cookie strategy once hosting topology is decided, rate-limit tuning (shared store before horizontal scaling), storage privacy verification, backups, and operational documentation.
