alter table outbox add column lease_until timestamptz;
create index outbox_pending on outbox(next_attempt_at) where dispatched_at is null;
create table pickup (
 booking_id uuid primary key references booking, local_time timestamp not null, location text not null, notes text not null, updated_at timestamptz not null default now()
);
