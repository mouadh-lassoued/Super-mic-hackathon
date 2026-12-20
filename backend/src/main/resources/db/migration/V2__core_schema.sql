CREATE TABLE phases (
    code VARCHAR(20) PRIMARY KEY,
    label VARCHAR(100) NOT NULL,
    max_score SMALLINT,
    controllable BOOLEAN NOT NULL,
    sort_order SMALLINT NOT NULL UNIQUE,
    CONSTRAINT chk_phases_code CHECK (code IN ('REGISTER', 'PROBLEM', 'IDEATE_BUILD', 'PITCH')),
    CONSTRAINT chk_phases_definition CHECK (
        (code = 'REGISTER' AND max_score IS NULL AND controllable = FALSE)
        OR (code = 'PROBLEM' AND max_score = 20 AND controllable = TRUE)
        OR (code = 'IDEATE_BUILD' AND max_score = 20 AND controllable = TRUE)
        OR (code = 'PITCH' AND max_score = 60 AND controllable = TRUE)
    )
);

INSERT INTO phases (code, label, max_score, controllable, sort_order) VALUES
    ('REGISTER', 'REGISTER', NULL, FALSE, 1),
    ('PROBLEM', 'PROBLÉMATIQUE', 20, TRUE, 2),
    ('IDEATE_BUILD', 'IDÉATION, MVP ET IMPLÉMENTATION', 20, TRUE, 3),
    ('PITCH', 'PITCH', 60, TRUE, 4);

CREATE TABLE teams (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(120) NOT NULL,
    verification_code_hash VARCHAR(64) NOT NULL UNIQUE,
    verification_code_ciphertext BYTEA,
    verification_code_generation INTEGER NOT NULL DEFAULT 1 CHECK (verification_code_generation > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_teams_name_not_blank CHECK (btrim(name) <> '')
);

CREATE UNIQUE INDEX ux_teams_name_lower ON teams (lower(name));

CREATE TABLE team_members (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    full_name VARCHAR(200) NOT NULL,
    email VARCHAR(320) NOT NULL,
    university VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_team_members_full_name_not_blank CHECK (btrim(full_name) <> ''),
    CONSTRAINT chk_team_members_email_not_blank CHECK (btrim(email) <> '')
);

CREATE INDEX ix_team_members_team_id ON team_members (team_id);
CREATE UNIQUE INDEX ux_team_members_email_lower ON team_members (lower(email));

CREATE TABLE admins (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(320) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(200),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_admins_email_not_blank CHECK (btrim(email) <> '')
);

CREATE UNIQUE INDEX ux_admins_email_lower ON admins (lower(email));

CREATE TABLE participant_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    revoked_by_admin_id UUID REFERENCES admins(id)
);

CREATE INDEX ix_participant_sessions_team_id ON participant_sessions (team_id);

CREATE TABLE team_phase_access (
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    phase_code VARCHAR(20) NOT NULL REFERENCES phases(code),
    is_unlocked BOOLEAN NOT NULL DEFAULT FALSE,
    unlocked_at TIMESTAMPTZ,
    updated_by_admin_id UUID REFERENCES admins(id),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (team_id, phase_code),
    CONSTRAINT chk_team_phase_access_controllable CHECK (phase_code IN ('PROBLEM', 'IDEATE_BUILD', 'PITCH'))
);

CREATE INDEX ix_team_phase_access_phase_unlocked ON team_phase_access (phase_code, is_unlocked);

CREATE TABLE submissions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    team_id UUID NOT NULL REFERENCES teams(id),
    phase_code VARCHAR(20) NOT NULL REFERENCES phases(code),
    version_number INTEGER NOT NULL CHECK (version_number > 0),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_REVIEW', 'APPROVED', 'REJECTED')),
    submitted_by_session_id UUID REFERENCES participant_sessions(id),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_submissions_team_phase_version UNIQUE (team_id, phase_code, version_number),
    CONSTRAINT chk_submissions_controllable_phase CHECK (phase_code IN ('PROBLEM', 'IDEATE_BUILD', 'PITCH'))
);

CREATE UNIQUE INDEX ux_submissions_one_open_per_phase
    ON submissions (team_id, phase_code)
    WHERE status IN ('PENDING_REVIEW', 'APPROVED');
CREATE INDEX ix_submissions_team_phase_version ON submissions (team_id, phase_code, version_number DESC);
CREATE INDEX ix_submissions_status ON submissions (status);
CREATE INDEX ix_submissions_submitted_at ON submissions (submitted_at);
CREATE INDEX ix_submissions_phase_status ON submissions (phase_code, status);

CREATE TABLE submission_files (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE CASCADE,
    file_role VARCHAR(30) NOT NULL CHECK (file_role IN ('PROBLEM_PDF', 'IDEATION_PDF', 'PITCH_DECK')),
    storage_bucket VARCHAR(100) NOT NULL,
    storage_key VARCHAR(500) NOT NULL UNIQUE,
    original_filename VARCHAR(255) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    sha256 VARCHAR(64) NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_submission_files_role UNIQUE (submission_id, file_role)
);

CREATE INDEX ix_submission_files_submission_id ON submission_files (submission_id);

CREATE TABLE submission_links (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE CASCADE,
    link_type VARCHAR(40) NOT NULL CHECK (link_type IN ('BMC_CANVA', 'IMPLEMENTATION', 'GRAPHIC_CHARTER', 'MARKETING_PLAN', 'INSTAGRAM')),
    implementation_kind VARCHAR(20) CHECK (implementation_kind IN ('GITHUB', 'VIDEO')),
    url TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_submission_links_type UNIQUE (submission_id, link_type),
    CONSTRAINT chk_submission_links_implementation_kind CHECK (
        (link_type = 'IMPLEMENTATION' AND implementation_kind IS NOT NULL)
        OR (link_type <> 'IMPLEMENTATION' AND implementation_kind IS NULL)
    ),
    CONSTRAINT chk_submission_links_url_length CHECK (char_length(url) <= 2048)
);

CREATE INDEX ix_submission_links_submission_id ON submission_links (submission_id);

CREATE TABLE submission_reviews (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id UUID NOT NULL UNIQUE REFERENCES submissions(id),
    reviewed_by_admin_id UUID NOT NULL REFERENCES admins(id),
    decision VARCHAR(20) NOT NULL CHECK (decision IN ('APPROVED', 'REJECTED')),
    rejection_note TEXT,
    resubmission_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    reviewed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_submission_reviews_approved_fields CHECK (
        decision = 'REJECTED' OR (rejection_note IS NULL AND resubmission_allowed = FALSE)
    )
);

CREATE INDEX ix_submission_reviews_admin ON submission_reviews (reviewed_by_admin_id);
CREATE INDEX ix_submission_reviews_reviewed_at ON submission_reviews (reviewed_at);

CREATE TABLE phase_scores (
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    phase_code VARCHAR(20) NOT NULL REFERENCES phases(code),
    score NUMERIC(5, 2) NOT NULL,
    entered_by_admin_id UUID NOT NULL REFERENCES admins(id),
    updated_by_admin_id UUID NOT NULL REFERENCES admins(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (team_id, phase_code),
    CONSTRAINT chk_phase_scores_phase CHECK (phase_code IN ('PROBLEM', 'IDEATE_BUILD', 'PITCH')),
    CONSTRAINT chk_phase_scores_range CHECK (
        score >= 0
        AND (
            (phase_code = 'PROBLEM' AND score <= 20)
            OR (phase_code = 'IDEATE_BUILD' AND score <= 20)
            OR (phase_code = 'PITCH' AND score <= 60)
        )
    )
);

CREATE INDEX ix_phase_scores_phase ON phase_scores (phase_code);

CREATE TABLE audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_admin_id UUID REFERENCES admins(id),
    action VARCHAR(80) NOT NULL,
    entity_type VARCHAR(50) NOT NULL,
    entity_id VARCHAR(100) NOT NULL,
    old_value JSONB,
    new_value JSONB,
    metadata JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_audit_logs_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_admin_id);
CREATE INDEX ix_audit_logs_created_at ON audit_logs (created_at DESC);
CREATE INDEX ix_audit_logs_action ON audit_logs (action);

CREATE TABLE email_deliveries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    team_id UUID NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    team_member_id UUID NOT NULL REFERENCES team_members(id) ON DELETE CASCADE,
    recipient_email VARCHAR(320) NOT NULL,
    purpose VARCHAR(40) NOT NULL CHECK (purpose IN ('TEAM_CODE')),
    code_generation INTEGER NOT NULL CHECK (code_generation > 0),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_attempt_at TIMESTAMPTZ,
    sent_at TIMESTAMPTZ,
    provider_message_id VARCHAR(255),
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_email_deliveries_recipient_generation UNIQUE (team_id, team_member_id, purpose, code_generation)
);

CREATE INDEX ix_email_deliveries_due ON email_deliveries (status, next_attempt_at);
CREATE INDEX ix_email_deliveries_team ON email_deliveries (team_id, code_generation);
