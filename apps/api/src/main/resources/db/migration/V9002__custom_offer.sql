alter table enquiry add column issued_quote_id uuid unique references quote;
