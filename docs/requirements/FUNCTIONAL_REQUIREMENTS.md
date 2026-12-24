# Functional Requirements

This document records agreed product behavior. Requirements are written as observable outcomes, not implementation prescriptions.

## 1. Team registration

### FR-REG-01 — Register a complete team
A single team member submits the registration for the whole team. Members do not register themselves individually.

### FR-REG-02 — Team size
A team must have at least 3 and at most 5 members. The backend must enforce this rule; frontend validation alone is insufficient.

### FR-REG-03 — Member information
For every member, collect:
- Full name (required)
- Email address (required)
- Phone number (required; added by owner 2026-12-24)
- University (optional)

### FR-REG-04 — Registration immutability for participants
After successful submission, participants cannot edit team information or add/remove members through the registration frontend.

### FR-REG-05 — Admin-managed changes
Only authenticated admins can modify team information or add/remove members after registration. Admin changes should be auditable.

### FR-REG-06 — Shared team code
Generate one six-digit code per team and email the same code to every registered member.

### FR-REG-07 — Registration confirmation
The registration frontend should clearly communicate whether registration succeeded. Do not expose the team code in public responses or URLs.

## 2. Participant authentication

### FR-AUTH-01 — Verify team code
The REGISTER room accepts the team's six-digit code. The backend verifies the code and establishes a participant session associated with that team.

### FR-AUTH-02 — Device-scoped session
A successful code entry authenticates the current device/browser session, not every device automatically.

### FR-AUTH-03 — Persistent session
A participant session persists across refreshes and browser restarts, subject to the chosen secure session mechanism.

### FR-AUTH-04 — Multiple devices
The same team code can be used to establish sessions on multiple devices at the same time. Each device has an independent session.

### FR-AUTH-05 — Session authorization
Every participant API operation must derive the team identity from the authenticated session, not trust a team ID supplied by the client.

## 3. Room and phase access

### FR-PHASE-01 — REGISTER is always open
REGISTER is always accessible and cannot be locked by admins.

### FR-PHASE-02 — Team-specific phase access
PROBLEM?, IDEATE + BUILD, and PITCH access are controlled independently for each team.

### FR-PHASE-03 — Arbitrary unlock order
Admins can unlock any phase for any team regardless of whether earlier phases were unlocked, submitted, or approved.

### FR-PHASE-04 — Individual unlock
Admins can unlock or lock a phase for an individual team.

### FR-PHASE-05 — Bulk unlock
Admins can unlock a phase for multiple teams or all teams. The UI must include a safety confirmation that identifies the phase and affected team count.

### FR-PHASE-06 — Manual control only
Only admins control locking and unlocking. Do not automatically lock phases when a deadline passes.

### FR-PHASE-07 — Participant access enforcement
The backend must enforce phase access. Hiding a room in the frontend is not an authorization mechanism.

### FR-PHASE-08 — Submission approval gate
A team must have an approved submission for a phase before it is considered approved for progression. However, an admin can override normal progression by unlocking any other phase directly.

## 4. Submissions

### FR-SUB-01 — Phase-specific instructions
The participant frontend communicates the required deliverables for each phase. The backend must accept and validate the agreed submission structure, but do not invent additional deliverables.

### FR-SUB-02 — Phase 1 submission
PROBLEM? requires a PDF document.

### FR-SUB-03 — Phase 2 submission
IDEATE + BUILD requires a PDF and the five specified links. See `SUBMISSIONS_AND_EVALUATION.md`.

### FR-SUB-04 — Phase 3 submission
PITCH requires a Pitch Deck upload. File format and size constraints are TBD.

### FR-SUB-05 — Admin review
A submission must be reviewed by an admin before it is approved or rejected.

### FR-SUB-06 — Rejection and resubmission
When rejecting a submission, an admin can write a rejection note explaining what is wrong. The admin also decides whether the team is allowed to resubmit.

### FR-SUB-07 — Resubmission restriction
A team can submit a replacement only when the latest submission has been rejected and resubmission has been explicitly allowed.

### FR-SUB-08 — Submission history
Preserve previous submission versions and their review decisions. A replacement must not silently overwrite the historical record.

### FR-SUB-09 — Downloadable files
Admins must be able to download submitted PDFs and Pitch Deck files from the admin dashboard.

### FR-SUB-10 — Link submissions
Store submitted URLs as structured values and validate that they are syntactically valid URLs. Do not assume that a URL is safe or accessible merely because it was submitted.

## 5. Evaluation and scores

### FR-EVAL-01 — Numerical scoring
Admins can enter numerical scores for each evaluated phase.

### FR-EVAL-02 — Maximum scores
- PROBLÉMATIQUE: 20 points.
- IDÉATION, MVP ET IMPLÉMENTATION: 20 points.
- PITCH: 60 points.

### FR-EVAL-03 — Score validation
The backend must reject scores below zero or above the phase maximum.

### FR-EVAL-04 — Approval is separate
A score and a submission decision are separate fields/concepts. Do not automatically approve a submission because it has a score, or assign a score because it was approved.

### FR-EVAL-05 — Total score
The participant/team total is the sum of the three phase scores, with a maximum of 100. If a phase has not been scored, represent it as unscored rather than silently treating it as a final zero.

### FR-EVAL-06 — Evaluator attribution
Record which admin entered or last changed a score.

## 6. Admin users

### FR-ADMIN-01 — Multiple admins
The system supports multiple organizer/admin accounts.

### FR-ADMIN-02 — Equal permissions
All admins have the same permissions. Do not invent a role hierarchy or separate admin permission levels.

### FR-ADMIN-03 — Admin capabilities
Admins can manage teams and members, lock/unlock phases, review submissions, permit/deny resubmission, enter scores, and view/download submissions.

## 7. Monitoring

### FR-MON-01 — Live overview
The admin dashboard provides an overview of teams and their current phase/access/submission state.

### FR-MON-02 — Progress visibility
Organizers can identify which teams have submitted, which submissions await review, and which teams have approvals or rejections.

### FR-MON-03 — Refresh behavior
The dashboard should reflect changes made by other admins and participants without requiring disruptive manual refreshes. The exact realtime mechanism is an implementation decision.

## 8. Explicitly out of scope / TBD

- Event-wide closure: postponed until a later team meeting.
- Submission deadlines: TBD.
- Automatic locking: not required.
- Phase 3 detailed scoring rubric: not provided.
- Pitch Deck file format and upload size: TBD.
- Admin/jury account distinction: TBD.
- Registration edit window before final submission: not specified; after submission, changes are admin-only.
