create table destination (
 id uuid primary key default gen_random_uuid(), slug text unique not null, name text not null, description text not null, image text not null, published boolean not null default true
);
create table supplier (
 id uuid primary key default gen_random_uuid(), name text unique not null, country text not null default 'TH', currency char(3) not null default 'THB', active boolean not null default true, contact text not null default ''
);
create table product (
 id uuid primary key default gen_random_uuid(), destination_id uuid not null references destination, supplier_id uuid references supplier,
 slug text unique not null, title text not null, description text not null, image text not null, type text not null check(type in ('PACKAGE','ACTIVITY','HOTEL','TRANSFER')),
 nights integer not null check(nights >= 0), base_minor bigint not null check(base_minor > 0), deposit_percent integer not null check(deposit_percent between 1 and 100),
 mode text not null check(mode in ('INSTANT','REQUEST')), published boolean not null default false,
 basis text not null check(basis in ('PERSON','ROOM_NIGHT','VEHICLE')), policy_version integer not null default 1,
 itinerary jsonb not null default '[]', created_at timestamptz not null default now()
);
create index product_catalog on product(destination_id, type, published);
create table price_calendar (
 product_id uuid not null references product, start_date date not null, end_date date not null, multiplier numeric(8,4) not null check(multiplier > 0),
 priority integer not null, primary key(product_id,start_date,priority), check (end_date >= start_date)
);
create table inventory (
 product_id uuid not null references product, service_date date not null, capacity integer not null check(capacity >= 0),
 held integer not null default 0 check(held >= 0), confirmed integer not null default 0 check(confirmed >= 0),
 primary key(product_id,service_date), check (held + confirmed <= capacity)
);
create table customer (
 subject text primary key, email text, display_name text, created_at timestamptz not null default now()
);
create table quote (
 id uuid primary key default gen_random_uuid(), customer_subject text not null references customer, product_id uuid not null references product,
 travel_start date not null, travel_end date not null, adults integer not null check(adults > 0), child_ages jsonb not null,
 rooms integer not null check(rooms > 0), units integer not null check(units > 0), currency char(3) not null default 'INR',
 total_minor bigint not null check(total_minor > 0), deposit_minor bigint not null check(deposit_minor between 1 and total_minor),
 expires_at timestamptz not null, status text not null, version integer not null default 1, policy_version integer not null,
 snapshot jsonb not null, created_at timestamptz not null default now(), check(travel_end >= travel_start)
);
create index quote_customer on quote(customer_subject,created_at);
create table booking (
 id uuid primary key default gen_random_uuid(), reference text unique not null, customer_subject text not null references customer,
 quote_id uuid unique not null references quote, status text not null, supplier_status text not null, supplier_reference text,
 financial_status text not null default 'UNPAID', hold_expires_at timestamptz, snapshot jsonb not null,
 contact jsonb not null, travellers jsonb not null, created_at timestamptz not null default now()
);
create index booking_customer on booking(customer_subject,created_at);
create index booking_expiry on booking(hold_expires_at) where status='PENDING_PAYMENT';
create table hold_item (
 booking_id uuid not null references booking, product_id uuid not null, service_date date not null, quantity integer not null check(quantity>0),
 primary key(booking_id,product_id,service_date), foreign key(product_id,service_date) references inventory(product_id,service_date)
);
create table payment_schedule (
 id uuid primary key default gen_random_uuid(), booking_id uuid not null references booking, milestone text not null,
 amount_minor bigint not null check(amount_minor>0), due_at timestamptz not null, status text not null default 'DUE', unique(booking_id,milestone)
);
create table payment (
 id uuid primary key default gen_random_uuid(), schedule_id uuid not null references payment_schedule,
 provider text not null, provider_order_id text unique not null, provider_payment_id text unique,
 amount_minor bigint not null check(amount_minor>0), currency char(3) not null, status text not null, created_at timestamptz not null default now()
);
create unique index one_active_payment on payment(schedule_id) where status in ('PENDING','SUCCESS','LATE');
create table payment_event (
 provider text not null, event_id text not null, payload_hash text not null, processing_status text not null, received_at timestamptz not null default now(), primary key(provider,event_id)
);
create table refund (
 id uuid primary key default gen_random_uuid(), payment_id uuid not null references payment, amount_minor bigint not null check(amount_minor>0), status text not null, created_at timestamptz not null default now()
);
create table enquiry (
 id uuid primary key default gen_random_uuid(), customer_subject text references customer, name text not null, email text not null,
 message text not null, status text not null default 'NEW', created_at timestamptz not null default now()
);
create table cancellation_request (
 booking_id uuid primary key references booking, reason text not null, status text not null default 'REQUESTED', requested_at timestamptz not null default now()
);
create table idempotency (
 subject text not null, operation text not null, key text not null, payload_hash text not null, result_id uuid,
 primary key(subject,operation,key)
);
create table audit_log (
 id uuid primary key default gen_random_uuid(), actor text not null, action text not null, target uuid not null, created_at timestamptz not null default now()
);
create table outbox (
 id uuid primary key default gen_random_uuid(), event_type text not null, booking_id uuid not null references booking, created_at timestamptz not null default now(),
 attempts integer not null default 0, next_attempt_at timestamptz not null default now(), dispatched_at timestamptz
);
