CREATE TABLE catalog_invalidation (
    product_id BIGINT PRIMARY KEY REFERENCES products(id),
    generation UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
