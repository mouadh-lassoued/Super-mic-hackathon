# API Contract (Conceptual)

This document describes the required backend capabilities, not final URL paths or request/response schemas. Final contracts should be agreed between frontend owners before implementation.

## General rules

- All business rules must be enforced by the backend.
- Use consistent error responses and validation messages.
- Never trust a team ID supplied by a participant client to establish ownership.
- Participant requests derive the team from the authenticated device session.
- Admin endpoints require authenticated admin identity.
- Do not expose verification codes, password hashes, session secrets, or private member data unnecessarily.
- Use pagination for team lists and submission lists.
- Use stable identifiers rather than team names as resource keys.

## Registration frontend

Required capabilities:

### Create team registration
Accept:
- Team registration fields (exact team-level fields still need confirmation).
- An array of 3–5 members.
- Each member's full name, email, phone number, and optional university (phone added by owner 2026-12-24).

Behavior:
- Validate team size.
- Validate required member fields and email syntax.
- Create the team and members transactionally.
- Generate one six-digit team code.
- Send the same code to every registered member.
- Return a registration confirmation without returning the plaintext code to an unauthenticated browser response.
- Handle email-delivery failures safely. The team must not be left in an ambiguous partially registered state.

### Registration status
If the registration frontend needs to display a confirmation/status page, expose only the minimum information required. Do not create a public team lookup that leaks member data.

## Participant frontend

### Verify team code
Accept the six-digit team code.

Behavior:
- Apply rate limiting and abuse protection.
- Verify the code securely.
- Create a persistent, device-scoped session.
- Return the participant's allowed team-facing context and current phase access.
- Multiple independent sessions for the same team must be supported.

### Get participant state
Return:
- Team display information needed by the participant frontend.
- The access state of the three controllable phases.
- Relevant submission state for the authenticated team.
- Review feedback that the team is allowed to see.

Do not return other teams' data.

### Submit phase deliverables
Accept the payload for the phase (revised by owner 2026-12-22 — text blocks and links, no PDFs):
- PROBLEM: six required text blocks (the six requirement questions); optional labeled generic links.
- IDEATE_BUILD: four required text blocks plus five named links.
- PITCH: one required pitch text block; optional labeled generic links.

Behavior:
- Reject submissions to locked phases.
- Validate required text blocks and links.
- Create a new submission version.
- Permit a new version only when the previous submission was rejected and resubmission was allowed.
- Do not permit participants to set their own status, score, reviewer, or approval state.

## Admin frontend

### Authentication
Support multiple organizer accounts with equal admin permissions.

### Team management
Required capabilities:
- List/search teams.
- View team details and members.
- Add, edit, or remove members.
- Enforce the 3–5 member limit.
- Edit team information after registration.
- Record who made the change.

### Phase access management
Required capabilities:
- View phase access per team.
- Unlock/lock one phase for one team.
- Bulk unlock a phase for selected teams or all teams.
- Show a confirmation dialog for bulk operations, including phase and affected team count.
- Support arbitrary phase order.
- Do not allow REGISTER to be locked.

### Submission review
Required capabilities:
- List submissions awaiting review.
- View submission metadata and links.
- Download attached files.
- Approve or reject.
- On rejection, optionally enter a rejection note and choose whether resubmission is allowed.
- View historical versions and review decisions.

### Scoring
Required capabilities:
- Enter/update phase scores.
- Enforce maximums: 20, 20, and 60.
- Record evaluator and timestamps.
- Display phase scores and total score.
- Keep scoring separate from review decisions.

### Dashboard monitoring
Provide a near-real-time or live-updating overview of:
- Total registered teams.
- Team count by phase access state.
- Submissions pending review.
- Approved and rejected submissions.
- Team progress and scores.

## Realtime behavior

The admin dashboard should reflect updates from other admins and participant submissions without requiring a full page reload. The participant frontend should reflect phase unlock/lock changes promptly. The exact transport (polling, WebSocket, database realtime, etc.) is a technology decision.

## Suggested endpoint grouping (not final)

- `/registration/...`
- `/participant/auth/...`
- `/participant/me/...`
- `/participant/submissions/...`
- `/admin/teams/...`
- `/admin/phases/...`
- `/admin/submissions/...`
- `/admin/scores/...`
- `/admin/dashboard/...`

Do not treat these suggested path prefixes as finalized API paths.
