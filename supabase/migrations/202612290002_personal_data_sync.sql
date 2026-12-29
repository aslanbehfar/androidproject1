-- Cloud sync for personal vehicle/health records and daily notes.
-- Personal data is visible only to its authenticated owner.

create table if not exists public.lifestyle_records (
  id uuid primary key,
  owner_id uuid not null references auth.users(id) on delete cascade,
  module text not null,
  record_type text not null,
  title text not null,
  value double precision,
  unit text not null default '',
  details text not null default '',
  event_at timestamptz not null default now(),
  reminder_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

create index if not exists idx_lifestyle_records_owner on public.lifestyle_records(owner_id);
create index if not exists idx_lifestyle_records_module on public.lifestyle_records(module);
create index if not exists idx_lifestyle_records_updated on public.lifestyle_records(updated_at);

alter table public.lifestyle_records enable row level security;
drop policy if exists "lifestyle_records_owner_access" on public.lifestyle_records;
create policy "lifestyle_records_owner_access" on public.lifestyle_records
for all to authenticated
using (owner_id = auth.uid())
with check (owner_id = auth.uid());

grant select, insert, update, delete on public.lifestyle_records to authenticated;

drop trigger if exists set_updated_at on public.lifestyle_records;
create trigger set_updated_at before update on public.lifestyle_records
for each row execute function public.set_updated_at();

create table if not exists public.daily_notes (
  owner_id uuid not null references auth.users(id) on delete cascade,
  date_key text not null,
  content text not null default '',
  updated_at timestamptz not null default now(),
  primary key (owner_id, date_key)
);

create index if not exists idx_daily_notes_owner on public.daily_notes(owner_id);
alter table public.daily_notes enable row level security;
drop policy if exists "daily_notes_owner_access" on public.daily_notes;
create policy "daily_notes_owner_access" on public.daily_notes
for all to authenticated
using (owner_id = auth.uid())
with check (owner_id = auth.uid());

grant select, insert, update, delete on public.daily_notes to authenticated;
