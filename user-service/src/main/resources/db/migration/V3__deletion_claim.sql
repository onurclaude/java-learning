ALTER TABLE user_deletions ADD COLUMN claim_id UUID;
ALTER TABLE user_deletions ADD COLUMN lease_until TIMESTAMPTZ;
