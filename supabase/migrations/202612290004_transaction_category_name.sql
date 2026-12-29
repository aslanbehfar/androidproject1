-- Store the user-facing transaction category label separately from the UUID category relation.
-- This allows built-in Persian categories without inserting category rows for every user.
alter table public.transactions
  add column if not exists category_name text not null default 'سایر';
