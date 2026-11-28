alter table payment add column reconcile_after timestamptz not null default now();
create index payment_reconcile_due on payment(reconcile_after)
 where provider='razorpay' and status in ('CREATED','PENDING','FAILED');

alter table refund add column provider_refund_id text unique;
alter table refund add column request_key uuid;
alter table refund add column reconcile_after timestamptz not null default now();
create unique index refund_idempotency on refund(payment_id,request_key) where request_key is not null;
create index refund_reconcile_due on refund(reconcile_after) where status='PENDING';
