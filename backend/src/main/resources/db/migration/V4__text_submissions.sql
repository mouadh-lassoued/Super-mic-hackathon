-- Submissions become structured text blocks plus links; PDF uploads are removed.
-- No production data exists yet, so submission_files is dropped outright.

DROP TABLE submission_files;

CREATE TABLE submission_texts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE CASCADE,
    block_key VARCHAR(40) NOT NULL CHECK (block_key IN (
        'PROBLEM', 'REFRAMED_QUESTION', 'OPTIMAL_IMPACT', 'POSSIBLE_SOLUTIONS',
        'CONTEXT_CONSTRAINTS', 'PITCH', 'MVP', 'SDG_INTERSECTION',
        'WRITTEN_PITCH', 'FEASIBILITY_TIMELINE')),
    content TEXT NOT NULL CHECK (char_length(content) BETWEEN 1 AND 10000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_submission_texts_block UNIQUE (submission_id, block_key)
);

CREATE INDEX ix_submission_texts_submission_id ON submission_texts (submission_id);

CREATE TABLE submission_generic_links (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE CASCADE,
    label VARCHAR(100),
    url TEXT NOT NULL,
    position INTEGER NOT NULL CHECK (position >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_submission_generic_links_position UNIQUE (submission_id, position),
    CONSTRAINT chk_submission_generic_links_url_length CHECK (char_length(url) <= 2048)
);

CREATE INDEX ix_submission_generic_links_submission_id ON submission_generic_links (submission_id);
