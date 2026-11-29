-- Core account tables
CREATE TABLE IF NOT EXISTS parents (
    id UUID PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    email_verified BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS children (
    id UUID PRIMARY KEY,
    nickname VARCHAR(32) NOT NULL,
    parent_id UUID NOT NULL,
    CONSTRAINT uk_child_parent_nickname UNIQUE (parent_id, nickname),
    CONSTRAINT fk_children_parent
        FOREIGN KEY (parent_id) REFERENCES parents(id)
);

-- Parent and child OTP records
CREATE TABLE IF NOT EXISTS parent_otps (
    id UUID PRIMARY KEY,
    parent_id UUID NOT NULL,
    code_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    CONSTRAINT fk_parent_otps_parent
        FOREIGN KEY (parent_id) REFERENCES parents(id)
);

CREATE INDEX IF NOT EXISTS idx_parent_otps_parent_created_at
    ON parent_otps(parent_id, created_at DESC);

CREATE TABLE IF NOT EXISTS child_otps (
    id UUID PRIMARY KEY,
    child_id UUID NOT NULL,
    code_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    CONSTRAINT fk_child_otps_child
        FOREIGN KEY (child_id) REFERENCES children(id)
);

CREATE INDEX IF NOT EXISTS idx_child_otps_child_created_at
    ON child_otps(child_id, created_at DESC);

-- OTP throttling and issuance history
CREATE TABLE IF NOT EXISTS otp_throttles (
    subject_key VARCHAR(64) PRIMARY KEY,
    attempts_remaining INTEGER NOT NULL,
    last_issued_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS otp_throttle_issuances (
    subject_key VARCHAR(64) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_otp_throttle_issuances_throttle
        FOREIGN KEY (subject_key) REFERENCES otp_throttles(subject_key)
);

CREATE INDEX IF NOT EXISTS idx_otp_throttle_issuances_subject_issued_at
    ON otp_throttle_issuances(subject_key, issued_at);

-- Game history and progress
CREATE TABLE IF NOT EXISTS game_history (
    id UUID PRIMARY KEY,
    child_id UUID NOT NULL,
    game_type VARCHAR(32) NOT NULL DEFAULT 'WORD_SCRAMBLE',
    level INTEGER NOT NULL,
    duration_seconds INTEGER NOT NULL,
    attempts INTEGER NOT NULL,
    stars_earned INTEGER NOT NULL,
    completed BOOLEAN NOT NULL,
    played_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_game_history_child
        FOREIGN KEY (child_id) REFERENCES children(id)
);

CREATE TABLE IF NOT EXISTS game_progress (
    child_id UUID PRIMARY KEY,
    highest_level INTEGER NOT NULL,
    total_stars INTEGER NOT NULL,
    current_streak INTEGER NOT NULL,
    longest_streak INTEGER NOT NULL,
    last_activity_date DATE,
    CONSTRAINT fk_game_progress_child
        FOREIGN KEY (child_id) REFERENCES children(id)
);

CREATE TABLE IF NOT EXISTS game_mode_progress (
    id UUID PRIMARY KEY,
    child_id UUID NOT NULL,
    game_type VARCHAR(32) NOT NULL,
    highest_level INTEGER NOT NULL,
    total_stars INTEGER NOT NULL,
    CONSTRAINT uk_game_mode_progress_child_type UNIQUE (child_id, game_type),
    CONSTRAINT fk_game_mode_progress_child
        FOREIGN KEY (child_id) REFERENCES children(id)
);

-- Registration verification and revoked JWTs
CREATE TABLE IF NOT EXISTS pending_registrations (
    id UUID PRIMARY KEY,
    parent_id UUID NOT NULL UNIQUE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    token_expires_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    email_change_count INTEGER NOT NULL,
    CONSTRAINT fk_pending_registrations_parent
        FOREIGN KEY (parent_id) REFERENCES parents(id)
);

CREATE INDEX IF NOT EXISTS idx_pending_registrations_expires_at
    ON pending_registrations(expires_at);

CREATE TABLE IF NOT EXISTS revoked_tokens (
    token_id UUID PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_revoked_tokens_expires_at
    ON revoked_tokens(expires_at);
