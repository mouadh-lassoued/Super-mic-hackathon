# Database Design (Proposed)

> Flyway migrations are applied incrementally: `V1__baseline.sql`, `V2__core_schema.sql`, `V3__admin_sessions.sql`, `V4__text_submissions.sql` (M9: `submission_files` dropped; `submission_texts` + `submission_generic_links` added), and `V5__member_phone.sql` (required member phone). Note: sections below still describe some pre-M9 details; the migrations are the authoritative schema.

## Conventions

- PostgreSQL on Supabase; schema changes only through Flyway migrations.
- UUID primary keys via `gen_random_uuid()`.
- `TIMESTAMPTZ` timestamps stored and handled in UTC.
- Enumerations as `VARCHAR` with `CHECK` constraints.
- Emails normalized to lowercase by the backend.
- Scores use `NUMERIC(5,2)` with phase-specific maximum checks.
- Absence of a `phase_scores` row means **unscored**, never zero.

## Tables

### `phases`

Seeded reference table.

- `code VARCHAR(20) PRIMARY KEY` — `REGISTER`, `PROBLEM`, `IDEATE_BUILD`, `PITCH`
- `label VARCHAR(100) NOT NULL`
- `max_score SMALLINT NULL` — 20 / 20 / 60; null for `REGISTER`
- `controllable BOOLEAN NOT NULL` — false only for `REGISTER`
- `sort_order SMALLINT NOT NULL UNIQUE`
- Checks enforce known codes, maximum scores, and that `REGISTER` is not controllable.

### `teams`

- `id UUID PRIMARY KEY`
- `name VARCHAR(120) NOT NULL` — confirmed team-level registration field
- `verification_code_hash VARCHAR(64) NOT NULL UNIQUE` — keyed HMAC-SHA256, never plaintext
- `verification_code_ciphertext BYTEA NULL` — temporary AES-256-GCM ciphertext for email delivery; cleared once all current-generation deliveries succeed
- `verification_code_generation INTEGER NOT NULL DEFAULT 1`
- `created_at`, `updated_at TIMESTAMPTZ NOT NULL`
- Unique index on `lower(name)`; team names are unique case-insensitively.

### `team_members`

- `id UUID PRIMARY KEY`
- `team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE`
- `full_name VARCHAR(200) NOT NULL`
- `email VARCHAR(320) NOT NULL`
- `university VARCHAR(200) NULL`
- `phone VARCHAR(30)` — required, added in `V5__member_phone.sql`; trimmed in the service layer. Enforced by `chk_team_members_phone_required` (`phone IS NOT NULL AND btrim(phone) <> ''`), created `NOT VALID`: every insert or update needs a phone, while members registered before V5 keep `NULL` until an admin edits them.
- `created_at`, `updated_at TIMESTAMPTZ NOT NULL`
- Indexes: `(team_id)`, `lower(email)`.
- Unique constraint: member emails are unique case-insensitively across all teams.
- Team size 3–5 is enforced in the service layer while holding a row lock on the team; concurrent admin edits must not violate the limit.

### `admins`

- `id UUID PRIMARY KEY`
- `email VARCHAR(320) NOT NULL`
- `password_hash VARCHAR(255) NOT NULL` — BCrypt hash; plaintext passwords are never stored.
- `display_name VARCHAR(200) NULL`
- `is_active BOOLEAN NOT NULL DEFAULT TRUE`
- `last_login_at TIMESTAMPTZ NULL`
- `created_at`, `updated_at TIMESTAMPTZ NOT NULL`
- Unique index on `lower(email)`.
- No role column: all admins have equal permissions. Admin accounts are provisioned internally (environment-based bootstrap or seed), not through public signup.

Admin sessions are stored server-side in Spring Session JDBC tables (`SPRING_SESSION`, `SPRING_SESSION_ATTRIBUTES`) created by `V3__admin_sessions.sql` and managed by Flyway.

### `participant_sessions`

- `id UUID PRIMARY KEY`
- `team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE`
- `token_hash VARCHAR(64) NOT NULL UNIQUE` — SHA-256 hex digest of the opaque cookie token; the raw token is never stored.
- `created_at`, `last_seen_at TIMESTAMPTZ NOT NULL`
- `expires_at TIMESTAMPTZ NULL` — set at creation to the configured lifetime (default 30 days).
- `revoked_at TIMESTAMPTZ NULL`
- `revoked_by_admin_id UUID NULL REFERENCES admins(id)`
- Multiple sessions per team are allowed; each device has an independent session and can be revoked independently.

### `team_phase_access`

- `team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE`
- `phase_code VARCHAR(20) NOT NULL REFERENCES phases(code)`
- `is_unlocked BOOLEAN NOT NULL DEFAULT FALSE`
- `unlocked_at TIMESTAMPTZ NULL`
- `updated_by_admin_id UUID NULL REFERENCES admins(id)`
- `updated_at TIMESTAMPTZ NOT NULL`
- `PRIMARY KEY (team_id, phase_code)`
- Check: `phase_code IN ('PROBLEM', 'IDEATE_BUILD', 'PITCH')`.
- Index: `(phase_code, is_unlocked)`.

### `submissions`

- `id UUID PRIMARY KEY`
- `team_id UUID NOT NULL REFERENCES teams(id)`
- `phase_code VARCHAR(20) NOT NULL REFERENCES phases(code)` — controllable phases only
- `version_number INT NOT NULL CHECK (version_number > 0)`
- `status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_REVIEW', 'APPROVED', 'REJECTED'))`
- `submitted_by_session_id UUID NULL REFERENCES participant_sessions(id)`
- `submitted_at TIMESTAMPTZ NOT NULL`
- `created_at`, `updated_at TIMESTAMPTZ NOT NULL`
- `UNIQUE (team_id, phase_code, version_number)`
- Partial unique index on `(team_id, phase_code)` where status is `PENDING_REVIEW` or `APPROVED`.
- Indexes: `(team_id, phase_code, version_number DESC)`, `(status)`, `(submitted_at)`, `(phase_code, status)`.

### `submission_texts` (M9, replaces `submission_files`)

- `id UUID PRIMARY KEY`
- `submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE CASCADE`
- `block_key VARCHAR(40) NOT NULL CHECK (block_key IN ('PROBLEM', 'REFRAMED_QUESTION', 'OPTIMAL_IMPACT', 'POSSIBLE_SOLUTIONS', 'CONTEXT_CONSTRAINTS', 'PITCH', 'MVP', 'SDG_INTERSECTION', 'WRITTEN_PITCH', 'FEASIBILITY_TIMELINE'))`
- `content TEXT NOT NULL CHECK (char_length(content) BETWEEN 1 AND 10000)`
- `created_at TIMESTAMPTZ NOT NULL`
- `UNIQUE (submission_id, block_key)`
- Required blocks per phase: PROBLEM → the six `PROBLEM`-phase keys; IDEATE_BUILD → `MVP`, `SDG_INTERSECTION`, `WRITTEN_PITCH`, `FEASIBILITY_TIMELINE`; PITCH → `PITCH`.

### `submission_generic_links` (M9)

- `id UUID PRIMARY KEY`
- `submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE CASCADE`
- `label VARCHAR(100) NULL`
- `url TEXT NOT NULL` (≤ 2048 characters, `http`/`https` syntax validated in the service)
- `position INTEGER NOT NULL CHECK (position >= 0)`
- `created_at TIMESTAMPTZ NOT NULL`
- `UNIQUE (submission_id, position)`; at most 10 rows per submission (service-enforced), PROBLEM and PITCH phases only.

### `submission_links`

- `id UUID PRIMARY KEY`
- `submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE CASCADE`
- `link_type VARCHAR(40) NOT NULL CHECK (link_type IN ('BMC_CANVA', 'IMPLEMENTATION', 'GRAPHIC_CHARTER', 'MARKETING_PLAN', 'INSTAGRAM'))`
- `implementation_kind VARCHAR(20) NULL CHECK (implementation_kind IN ('GITHUB', 'VIDEO'))`
- `url TEXT NOT NULL`
- `created_at TIMESTAMPTZ NOT NULL`
- `UNIQUE (submission_id, link_type)`
- Check: `IMPLEMENTATION` requires `implementation_kind`; other link types require it to be null.
- URLs are validated for `http`/`https` syntax; the backend never fetches them.

### `submission_reviews`

- `id UUID PRIMARY KEY`
- `submission_id UUID NOT NULL UNIQUE REFERENCES submissions(id)`
- `reviewed_by_admin_id UUID NOT NULL REFERENCES admins(id)`
- `decision VARCHAR(20) NOT NULL CHECK (decision IN ('APPROVED', 'REJECTED'))`
- `rejection_note TEXT NULL`
- `resubmission_allowed BOOLEAN NOT NULL DEFAULT FALSE`
- `reviewed_at TIMESTAMPTZ NOT NULL`
- Checks: approved reviews cannot have a rejection note or allow resubmission.
- Append-only; one immutable review per submission version.

### `phase_scores`

- `team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE`
- `phase_code VARCHAR(20) NOT NULL REFERENCES phases(code)`
- `score NUMERIC(5,2) NOT NULL`
- `entered_by_admin_id UUID NOT NULL REFERENCES admins(id)`
- `updated_by_admin_id UUID NOT NULL REFERENCES admins(id)`
- `created_at`, `updated_at TIMESTAMPTZ NOT NULL`
- `PRIMARY KEY (team_id, phase_code)`
- Checks: phase is controllable; score is `>= 0` and within 20 / 20 / 60.

### `audit_logs`

- `id BIGSERIAL PRIMARY KEY`
- `actor_admin_id UUID NULL REFERENCES admins(id)`
- `action VARCHAR(80) NOT NULL`
- `entity_type VARCHAR(50) NOT NULL`
- `entity_id VARCHAR(100) NOT NULL`
- `old_value JSONB NULL`
- `new_value JSONB NULL`
- `metadata JSONB NULL`
- `created_at TIMESTAMPTZ NOT NULL`
- Append-only. Never stores codes, tokens, passwords, or submission text content.

## ER diagram

```mermaid
erDiagram
    PHASES ||--o{ TEAM_PHASE_ACCESS : grants
    TEAMS ||--|{ TEAM_MEMBERS : owns
    TEAMS ||--|{ TEAM_PHASE_ACCESS : has
    TEAMS ||--o{ PARTICIPANT_SESSIONS : authenticates
    TEAMS ||--o{ SUBMISSIONS : submits
    PHASES ||--o{ SUBMISSIONS : categorizes
    SUBMISSIONS ||--|{ SUBMISSION_TEXTS : contains
    SUBMISSIONS ||--o{ SUBMISSION_LINKS : contains
    SUBMISSIONS ||--o{ SUBMISSION_GENERIC_LINKS : contains
    SUBMISSIONS ||--o| SUBMISSION_REVIEWS : reviewed_by
    ADMINS ||--o{ SUBMISSION_REVIEWS : writes
    TEAMS ||--o{ PHASE_SCORES : receives
    PHASES ||--o{ PHASE_SCORES : scores
    ADMINS ||--o{ PHASE_SCORES : enters
    ADMINS ||--o{ AUDIT_LOGS : performs
    ADMINS ||--o{ TEAM_PHASE_ACCESS : updates
    ADMINS ||--o{ PARTICIPANT_SESSIONS : revokes
    PARTICIPANT_SESSIONS ||--o{ SUBMISSIONS : submitted_by
```

## Transaction rules

- Registration inserts team, members, phase-access rows, and code hash atomically; email dispatch happens after commit.
- Admin member add/remove locks the team row, rechecks 3–5, mutates, and writes an audit record in one transaction.
- Submission creation locks the team/phase state, verifies unlock and resubmission rules, allocates the next version, and inserts submission + text blocks + links atomically.
- Review locks the submission, requires `PENDING_REVIEW`, inserts the review, updates status, and writes an audit record in one transaction.
- Score upsert validates range and writes old/new values to the audit log in the same transaction.
- Bulk unlock validates the expected affected count and writes audit records atomically.
