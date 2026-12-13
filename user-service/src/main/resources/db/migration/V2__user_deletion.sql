CREATE TABLE user_deletions (
    id UUID PRIMARY KEY,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    attempts INTEGER NOT NULL DEFAULT 0,
    completed_at TIMESTAMPTZ
);
CREATE INDEX user_deletions_pending_idx ON user_deletions(next_attempt_at) WHERE completed_at IS NULL;
