create table products(id bigint primary key, name varchar(120) not null, price_cents bigint not null check(price_cents>=0), stock int not null check(stock>=0));
insert into products values(1,'Mechanical keyboard',150000,10),(2,'Mouse',50000,100);
create table reservations(order_id uuid primary key, product_id bigint not null, quantity int not null check(quantity>0), status varchar(20) not null);
create table outbox(id uuid primary key, aggregate_id uuid not null, payload text not null, trace_context text not null, created_at timestamptz not null default now(), published_at timestamptz);
create index outbox_pending_idx on outbox(created_at) where published_at is null;
