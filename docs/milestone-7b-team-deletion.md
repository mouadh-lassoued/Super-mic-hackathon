# Milestone 7b — Admin Team Deletion

This document records the post-M7 addition of admin team deletion, requested by the owner on 2026-12-21 ("admins should be able to delete teams").

## Policy (owner request; implementation assumptions documented)

The owner requested team deletion without specifying data-handling details. The implemented policy, reversible if the owner decides otherwise:

- Deleting a team **permanently removes everything**: members, phase access, participant sessions, email deliveries, scores, and all submissions with their files, links, and reviews.
- Stored files are deleted **best-effort** before the database rows; failures are counted in audit metadata (`storageCleanupFailures`) and do not block deletion. Orphan objects are possible if storage is unavailable (consistent with the existing submission orphan note).
- A `TEAM_DELETED` audit record captures a snapshot (team name, members, phase states, submission count) in the same transaction; audit history survives team deletion.
- The admin UI requires an **explicit confirmation dialog** stating the team name, member count, and consequences.
- The 3–5 member rule is unchanged; removal below 3 remains blocked (`TEAM_MEMBER_MINIMUM_REQUIRED`). Team deletion is the owner's chosen path for removing unwanted registrations.

## Implementation

Backend:

- `DELETE /api/v1/admin/teams/{teamId}` (`AdminTeamController`) → `204`, admin role + CSRF.
- `AdminTeamService.deleteTeam`: locks the team row (`404 TEAM_NOT_FOUND` if unknown), collects submissions/files, best-effort storage cleanup, writes the `TEAM_DELETED` audit snapshot, deletes reviews → links → files (flushed) → submissions (batch) → team. Database `ON DELETE CASCADE` handles members, phase access, sessions, email deliveries, and scores.
- Ordering note: derived child deletes are flushed before `deleteAllInBatch(submissions)` because the batch delete executes immediately while derived deletes are queued in the persistence context (an initial implementation hit the `submission_reviews` foreign key; fixed and covered by tests).
- No schema migration: deletion order respects the existing foreign keys (`submissions.team_id` intentionally has no cascade).

Admin frontend:

- `adminApi.deleteTeam`; Team detail page "Danger zone" card with a Delete team button and a confirmation dialog (Cancel / Permanently delete); on success returns to the team list; on failure shows the Problem Details message and stays on the page.

## Tests

`backend/src/test/java/com/supermariohackathon/admin/TeamDeletionIntegrationTest.java` (4 tests):

- Full cascade: team with members, phase access, session, email delivery, submission + stored file + link + review, and score → `204`; all related rows gone; stored file removed from disk; `TEAM_DELETED` audit snapshot correct; the deleted team's participant cookie returns `401`.
- Team without submissions deletes cleanly.
- Unknown team → `404 TEAM_NOT_FOUND`.
- Authorization: unauthenticated (with valid CSRF) → `401`; participant cookie → `403`; admin without CSRF → `403`; team untouched.

`admin/src/TeamDetailPage.test.tsx` (4 tests): confirmation required (cancel deletes nothing), confirm calls the API and returns to the list, failure shows an error and stays, member Remove disabled at 3 members.

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend tests | `cd backend && mvn test` | Passed; 64 tests, 0 failures |
| Admin lint/test/build | `npm run lint && npm run test && npm run build` | Passed; 17 tests; 0 lint errors |

Registration and participant apps were not modified.
