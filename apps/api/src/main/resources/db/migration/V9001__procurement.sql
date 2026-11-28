create table supplier_rate (
 product_id uuid not null references product, supplier_id uuid not null references supplier,
 start_date date not null, end_date date not null, priority integer not null,
 currency char(3) not null check(currency in ('THB','INR')), amount_major numeric(12,2) not null check(amount_major>0),
 markup_percent numeric(7,4) not null check(markup_percent>=0), check(end_date>=start_date),
 primary key(product_id,supplier_id,start_date,priority)
);
create table exchange_rate (
 observed_on date primary key, thb_to_inr numeric(12,6) not null check(thb_to_inr>0)
);
create table quote_revision (
 quote_id uuid not null references quote, version integer not null, snapshot jsonb not null,
 created_at timestamptz not null default now(), primary key(quote_id,version)
);
insert into quote_revision(quote_id,version,snapshot) select id,version,snapshot from quote;
