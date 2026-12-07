create table orders(id uuid primary key, request_key varchar(128) not null unique, product_id bigint not null, quantity int not null check(quantity>0), amount_cents bigint not null check(amount_cents>=0), simulate_decline boolean not null, status varchar(30) not null, correlation_id varchar(128) not null, created_at timestamptz not null default now());
create table order_view(id uuid primary key, product_id bigint not null, quantity int not null, amount_cents bigint not null, status varchar(30) not null, updated_at timestamptz not null default now());
create index order_view_status_idx on order_view(status,updated_at);
create table outbox(id uuid primary key, aggregate_id uuid not null, payload text not null, trace_context text not null, created_at timestamptz not null default now(), published_at timestamptz);
create index outbox_pending_idx on outbox(created_at) where published_at is null;
