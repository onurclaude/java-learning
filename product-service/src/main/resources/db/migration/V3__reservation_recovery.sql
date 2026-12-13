ALTER TABLE reservations ADD COLUMN user_id UUID;
ALTER TABLE reservations ADD COLUMN amount_cents BIGINT;
ALTER TABLE reservations ADD COLUMN simulate_decline BOOLEAN;
