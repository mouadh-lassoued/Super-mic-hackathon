# Admin Platform Requirements

The admin platform is a separate frontend connected to the shared backend. Multiple organizers use it. All admins have equal permissions.

## 1. Dashboard overview

Show a useful operational snapshot:
- Total teams registered.
- Total participants.
- Teams with each phase unlocked.
- Submissions awaiting review.
- Approved and rejected submissions.
- Team scores and progress.

The dashboard should update promptly as teams submit work and admins change phase access or review submissions.

## 2. Team management

Admins need to:
- Browse, search, and inspect teams.
- View team members and contact details.
- Add members after registration.
- Edit member details.
- Remove members if needed.
- Edit team-level details.
- See registration and verification status.

The backend must enforce the 3–5 member limit. If an admin removes a member from a three-person team, the system must prevent the team from falling below the minimum unless the product owner defines an exception.

## 3. Phase management

Display all teams and their access state for:
- PROBLEM?
- IDEATE + BUILD
- PITCH

Admins can:
- Unlock/lock one phase for one team.
- Unlock a phase for selected teams.
- Unlock a phase for all teams.
- Unlock phases in any order.
- See whether a team has submitted and whether the submission is approved.

REGISTER is always open and must not have a lock control.

### Bulk operation safety

Before a bulk unlock:
- Show the exact phase being unlocked.
- Show the number of teams affected.
- Require explicit confirmation.
- Avoid ambiguous labels such as a generic "Unlock all" without stating what is being unlocked.
- Consider recording the action in an audit log.

## 4. Submission review

Provide filters for:
- Phase.
- Pending review.
- Approved.
- Rejected.
- Resubmission allowed.

For each submission, show:
- Team.
- Phase.
- Version.
- Submission timestamp.
- The submission text blocks, each clearly labeled (revised by owner 2026-12-22 — no PDF/Pitch Deck downloads).
- Phase 2 named links and any generic links, each clearly labeled.
- Previous versions and review history.

Admin actions:
- Approve.
- Reject.
- On rejection, optionally enter a note and choose whether resubmission is allowed.

Do not combine approval with phase unlocking. Admins make those decisions independently.

## 5. Scoring

Provide score entry for each evaluated phase:
- PROBLEM? out of 20.
- IDEATE + BUILD out of 20.
- PITCH out of 60.

Show:
- Score.
- Maximum score.
- Admin who entered/changed it.
- Last updated timestamp.
- Total out of 100.

A missing score should be shown as unscored, not as a confirmed zero.

## 6. Admin accounts

Support multiple admin accounts. All have identical permissions. No role matrix or admin hierarchy is required in the current scope.

## 7. Explicitly deferred

Do not implement a global event closure button or closure workflow yet. This will be discussed with the team at a later meeting.
