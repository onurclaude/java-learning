ALTER TABLE outbox ADD COLUMN claim_id UUID;
ALTER TABLE outbox ADD COLUMN lease_until TIMESTAMPTZ;
ALTER TABLE outbox ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE outbox ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;
CREATE INDEX outbox_aggregate_pending_idx ON outbox(aggregate_id, created_at, id) WHERE published_at IS NULL;
