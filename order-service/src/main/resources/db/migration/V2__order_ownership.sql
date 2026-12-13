-- Preserve historical orders without assigning an unverified owner.
ALTER TABLE orders ADD COLUMN user_id UUID;
ALTER TABLE order_view ADD COLUMN user_id UUID;
ALTER TABLE orders DROP CONSTRAINT orders_request_key_key;
CREATE UNIQUE INDEX orders_owner_request_key_idx ON orders(user_id, request_key);
CREATE INDEX order_view_owner_id_idx ON order_view(user_id, id);
