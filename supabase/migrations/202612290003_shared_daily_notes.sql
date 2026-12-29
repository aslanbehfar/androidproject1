-- Shared daily notes only. Personal notes stay in Room and are never uploaded.
-- Existing rows in the old table were personal (owner/date primary key), so remove them
-- from the server rather than silently retaining private content in the cloud.
delete from public.daily_notes;

alter table public.daily_notes
  drop constraint if exists daily_notes_pkey;

alter table public.daily_notes
  add column if not exists id uuid default gen_random_uuid(),
  add column if not exists shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  add column if not exists deleted_at timestamptz;

update public.daily_notes set id = gen_random_uuid() where id is null;
alter table public.daily_notes alter column id set not null;
alter table public.daily_notes alter column shared_space_id set not null;
alter table public.daily_notes add constraint daily_notes_pkey primary key (id);

create unique index if not exists idx_daily_notes_shared_date
  on public.daily_notes(shared_space_id, date_key);
create index if not exists idx_daily_notes_space on public.daily_notes(shared_space_id);

alter table public.daily_notes enable row level security;
drop policy if exists daily_notes_owner_access on public.daily_notes;
drop policy if exists daily_notes_group_member_access on public.daily_notes;
drop policy if exists daily_notes_group_select on public.daily_notes;
drop policy if exists daily_notes_group_insert on public.daily_notes;
drop policy if exists daily_notes_group_update on public.daily_notes;
drop policy if exists daily_notes_group_delete on public.daily_notes;

create policy daily_notes_group_select on public.daily_notes
for select to authenticated
using (shared_space_id is not null and public.is_space_member(shared_space_id));

create policy daily_notes_group_insert on public.daily_notes
for insert to authenticated
with check (
  owner_id = auth.uid()
  and shared_space_id is not null
  and public.is_space_member(shared_space_id)
);

-- Any current group member may edit a shared note; the trigger below keeps its creator unchanged.
create policy daily_notes_group_update on public.daily_notes
for update to authenticated
using (shared_space_id is not null and public.is_space_member(shared_space_id))
with check (shared_space_id is not null and public.is_space_member(shared_space_id));

create policy daily_notes_group_delete on public.daily_notes
for delete to authenticated
using (shared_space_id is not null and public.is_space_member(shared_space_id));

create or replace function public.prevent_daily_note_owner_change()
returns trigger
language plpgsql
set search_path = public
as $$
begin
  if new.owner_id <> old.owner_id then
    raise exception 'owner_id cannot be changed';
  end if;
  return new;
end;
$$;

drop trigger if exists prevent_daily_note_owner_change on public.daily_notes;
create trigger prevent_daily_note_owner_change
before update on public.daily_notes
for each row execute function public.prevent_daily_note_owner_change();

grant select, insert, update, delete on public.daily_notes to authenticated;
