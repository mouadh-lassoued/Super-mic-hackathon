# Domain Model (Proposed)

This is a conceptual starting point, not a finalized physical database schema. The coding agent must discuss material schema decisions before migrations are generated.

## Core entities

### Team
Represents one registered hackathon team.

Suggested attributes:
- `id`
- `name` (if team name is collected; confirm exact registration fields)
- `verification_code_hash` (never store the plaintext code if a secure hash strategy is used)
- `registration_status`
- `created_at`
- `updated_at`

The six-digit code belongs to the team and is shared with all members. The code is not an individual member credential.

### TeamMember
Represents one person in a team.

Suggested attributes:
- `id`
- `team_id`
- `full_name`
- `email`
- `university` (nullable)
- `phone` (required; added by owner 2026-12-24)
- `created_at`
- `updated_at`

Enforce 3–5 members per team in backend business logic and protect concurrent admin edits from violating the constraint.

### Admin
Represents an organizer who can access the admin platform.

Suggested attributes:
- `id`
- authentication subject / identity-provider ID
- `email`
- `created_at`
- `last_login_at`
- `is_active`

All admins have equal permissions. Do not create admin sub-roles.

### Phase
Represents a fixed hackathon room/phase.

Known phases:
- `REGISTER`
- `PROBLEM`
- `IDEATE_BUILD`
- `PITCH`

REGISTER is always accessible. The other three phases are team-controlled.

### TeamPhaseAccess
Represents the access state for one team and one phase.

Suggested attributes:
- `id`
- `team_id`
- `phase_id`
- `is_unlocked`
- `unlocked_by_admin_id`
- `updated_at`

Add a unique constraint on `(team_id, phase_id)`.

### Submission
Represents one version of a team's submission for one phase.

Suggested attributes:
- `id`
- `team_id`
- `phase_id`
- `version_number`
- `status` (`PENDING_REVIEW`, `APPROVED`, `REJECTED`)
- `submitted_at`
- `created_at`

Preserve versions rather than overwriting previous submissions. Define whether one submission version is represented by a parent submission plus child items, or by one row with a version number.

### SubmissionText (revised by owner 2026-12-22 — replaces SubmissionFile)
Represents one required text block of a submission. No files are accepted anymore.

Suggested attributes:
- `id`
- `submission_id`
- `block_key`
- `content`

Phase 1 requires six text blocks (the six requirement questions). Phase 2 requires four text blocks plus the five named links. Phase 3 requires one pitch text block plus optional generic links.

### SubmissionGenericLink (added 2026-12-22)
Represents an optional labeled URL on PROBLEM/PITCH submissions (at most 10, order preserved).

Suggested attributes:
- `id`
- `submission_id`
- `label` (nullable)
- `url`
- `position`

### SubmissionLink
Represents a named URL attached to a submission.

Suggested attributes:
- `id`
- `submission_id`
- `link_type`
- `url`

Phase 2 link types:
- `BMC_CANVA`
- `IMPLEMENTATION_GITHUB_OR_VIDEO`
- `GRAPHIC_CHARTER`
- `MARKETING_PLAN`
- `INSTAGRAM`

For `IMPLEMENTATION_GITHUB_OR_VIDEO`, store the selected kind as well as the URL.

### SubmissionReview
Represents an admin's review decision for a submission version.

Suggested attributes:
- `id`
- `submission_id`
- `reviewed_by_admin_id`
- `decision` (`APPROVED`, `REJECTED`)
- `rejection_note` (nullable)
- `resubmission_allowed` (boolean; relevant when rejected)
- `reviewed_at`

Keep review history immutable or append-only where practical.

### PhaseScore
Represents a numerical score for a team's phase.

Suggested attributes:
- `id`
- `team_id`
- `phase_id`
- `score`
- `maximum_score`
- `entered_by_admin_id`
- `created_at`
- `updated_at`

Known maximums: PROBLEM 20, IDEATE_BUILD 20, PITCH 60. The backend must enforce the maximum.

## Relationships

- Team has 3–5 TeamMembers.
- Team has one access record per controllable phase.
- Team has many submission versions per phase over time.
- Submission has zero or more files and links.
- Submission has review history.
- Team has at most one current score per evaluated phase, with score-change history retained if scores can be edited.
- Admin performs team modifications, phase access changes, reviews, and scoring actions.

## Important modeling notes

- Do not model a team's shared six-digit code as a member-level code.
- Do not treat phase unlock state as the same thing as submission approval.
- Do not treat score as the same thing as review status.
- Do not assume strict phase ordering.
- Do not hardcode event closure behavior.
- Decide how participant sessions are represented after the technology stack is confirmed.
- Consider an audit log for admin actions, especially member edits, bulk unlocks, review decisions, and score changes.
