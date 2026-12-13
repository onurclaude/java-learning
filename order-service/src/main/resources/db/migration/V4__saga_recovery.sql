ALTER TABLE orders ADD COLUMN status_updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE orders ADD COLUMN recovery_attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN last_recovery_at TIMESTAMPTZ;
CREATE INDEX orders_recovery_idx ON orders(status_updated_at)
    WHERE status IN ('PENDING','AWAITING_PAYMENT','CANCELLING');
