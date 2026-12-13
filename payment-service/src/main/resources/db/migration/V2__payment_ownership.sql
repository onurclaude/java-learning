ALTER TABLE payments ADD COLUMN user_id UUID;
CREATE INDEX payments_owner_order_idx ON payments(user_id, order_id);
