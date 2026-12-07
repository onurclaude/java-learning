create table payments(order_id uuid primary key, amount_cents bigint not null check(amount_cents>=0), status varchar(20) not null, created_at timestamptz not null default now());
create table outbox(id uuid primary key, aggregate_id uuid not null, payload text not null, trace_context text not null, created_at timestamptz not null default now(), published_at timestamptz);
create index outbox_pending_idx on outbox(created_at) where published_at is null;
