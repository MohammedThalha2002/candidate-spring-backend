-- Trigram index support for fast case-insensitive "contains" search (ILIKE '%term%').
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE candidates (
    id                 UUID         PRIMARY KEY,
    first_name         VARCHAR(100) NOT NULL,
    last_name          VARCHAR(100) NOT NULL,
    email              VARCHAR(254) NOT NULL,
    phone              VARCHAR(20),
    current_title      VARCHAR(150),
    current_company    VARCHAR(150),
    location           VARCHAR(150),
    experience_years   NUMERIC(3, 1) CONSTRAINT ck_candidates_experience CHECK (experience_years BETWEEN 0 AND 60),
    notice_period_days INTEGER       CONSTRAINT ck_candidates_notice CHECK (notice_period_days BETWEEN 0 AND 365),
    status             VARCHAR(20)  NOT NULL
        CONSTRAINT ck_candidates_status CHECK (status IN ('NEW', 'SCREENING', 'INTERVIEWING', 'OFFERED', 'HIRED', 'REJECTED')),
    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL,
    deleted_at         TIMESTAMPTZ,
    -- Denormalised, lower-cased text used by free-text search. Kept in sync by Postgres itself.
    search_text        TEXT GENERATED ALWAYS AS (
        lower(first_name || ' ' || last_name || ' ' || email || ' '
              || coalesce(current_title, '') || ' ' || coalesce(current_company, ''))
    ) STORED
);

-- Email is unique among non-deleted candidates only, so a soft-deleted candidate can be re-added.
CREATE UNIQUE INDEX uk_candidates_email_active ON candidates (email) WHERE deleted_at IS NULL;

-- Default listing order (newest first) and the most common filter (status).
CREATE INDEX idx_candidates_created ON candidates (created_at DESC, id DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_candidates_status_created ON candidates (status, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_candidates_experience ON candidates (experience_years) WHERE deleted_at IS NULL;

-- Trigram indexes make '%term%' searches use an index instead of a full table scan.
CREATE INDEX idx_candidates_search_trgm ON candidates USING gin (search_text gin_trgm_ops);
CREATE INDEX idx_candidates_location_trgm ON candidates USING gin (lower(location) gin_trgm_ops);

CREATE TABLE candidate_skills (
    candidate_id UUID        NOT NULL REFERENCES candidates (id) ON DELETE CASCADE,
    skill        VARCHAR(50) NOT NULL,
    PRIMARY KEY (candidate_id, skill)
);

-- "Find candidates having skill X" goes through this index.
CREATE INDEX idx_candidate_skills_skill ON candidate_skills (skill, candidate_id);
