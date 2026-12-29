-- Family spaces, invitation codes, and shared-row permissions for LifeManager.
-- Apply once in the Arianet SQL editor after the initial schema.

create table if not exists public.family_invites (
  id uuid primary key default gen_random_uuid(),
  space_id uuid not null references public.shared_spaces(id) on delete cascade,
  code text not null unique,
  created_by uuid not null references auth.users(id) on delete cascade,
  expires_at timestamptz not null,
  max_uses integer not null default 20 check (max_uses > 0),
  uses integer not null default 0 check (uses >= 0),
  created_at timestamptz not null default now()
);

create table if not exists public.finance_records (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  record_type text not null check (record_type in ('budgets', 'debts', 'installments', 'savings')),
  title text not null,
  amount_toman bigint not null check (amount_toman >= 0),
  details text not null default '',
  due_at timestamptz,
  paid_month_key text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);


create index if not exists idx_finance_records_owner on public.finance_records(owner_id);
create index if not exists idx_finance_records_space on public.finance_records(shared_space_id);
drop trigger if exists set_updated_at on public.finance_records;
create trigger set_updated_at before update on public.finance_records
for each row execute function public.set_updated_at();

grant select, insert, update, delete on public.finance_records to authenticated;

alter table public.family_invites enable row level security;
drop policy if exists "members_insert_by_space_owner" on public.shared_space_members;
-- No direct client policies: invite codes are only returned by controlled RPCs.

create or replace function public.is_same_space_user(target_user uuid)
returns boolean
language sql stable security definer
set search_path = public
as $$
  select exists (
    select 1
    from public.shared_space_members mine
    join public.shared_space_members theirs on theirs.space_id = mine.space_id
    where mine.user_id = auth.uid() and theirs.user_id = target_user
  );
$$;

drop policy if exists "profiles_select_own" on public.profiles;
create policy "profiles_select_own_or_family" on public.profiles for select
using (id = auth.uid() or public.is_same_space_user(id));

-- Members can see and edit shared rows, while private rows remain owner-only.
do $$
declare t text;
begin
  foreach t in array array[
    'categories','accounts','transactions','finance_records','tasks','budgets','debts',
    'habits','goals','vehicles','reminders','events'
  ] loop
    execute format('drop policy if exists "member_access" on public.%I', t);
    execute format('drop policy if exists "private_or_shared_select" on public.%I', t);
    execute format('drop policy if exists "own_insert" on public.%I', t);
    execute format('drop policy if exists "member_update" on public.%I', t);
    execute format('drop policy if exists "member_delete" on public.%I', t);

    execute format(
      'create policy "private_or_shared_select" on public.%I for select using ((shared_space_id is null and owner_id = auth.uid()) or (shared_space_id is not null and public.is_space_member(shared_space_id)))',
      t
    );
    execute format(
      'create policy "own_insert" on public.%I for insert with check (owner_id = auth.uid() and (shared_space_id is null or public.is_space_member(shared_space_id)))',
      t
    );
    execute format(
      'create policy "member_update" on public.%I for update using ((shared_space_id is null and owner_id = auth.uid()) or (shared_space_id is not null and public.is_space_member(shared_space_id))) with check ((shared_space_id is null and owner_id = auth.uid()) or (shared_space_id is not null and public.is_space_member(shared_space_id)))',
      t
    );
    execute format(
      'create policy "member_delete" on public.%I for delete using ((shared_space_id is null and owner_id = auth.uid()) or (shared_space_id is not null and public.is_space_member(shared_space_id)))',
      t
    );
  end loop;
end;
$$;

-- A row's original creator cannot be silently replaced by another family member.
create or replace function public.prevent_owner_id_change()
returns trigger language plpgsql
set search_path = public
as $$
begin
  if new.owner_id <> old.owner_id then
    raise exception 'owner_id cannot be changed';
  end if;
  return new;
end;
$$;

do $$
declare t text;
begin
  foreach t in array array[
    'categories','accounts','transactions','finance_records','tasks','budgets','debts',
    'habits','goals','vehicles','reminders','events'
  ] loop
    execute format('drop trigger if exists prevent_owner_id_change on public.%I', t);
    execute format(
      'create trigger prevent_owner_id_change before update on public.%I for each row execute function public.prevent_owner_id_change()',
      t
    );
  end loop;
end;
$$;

-- A transaction must always belong to the same personal/shared scope as its account.
create or replace function public.validate_transaction_account_scope()
returns trigger language plpgsql security definer
set search_path = public
as $$
declare account_owner uuid; account_space uuid;
begin
  select owner_id, shared_space_id into account_owner, account_space
  from public.accounts where id = new.account_id and deleted_at is null;

  if not found then
    raise exception 'Account not found or deleted';
  end if;

  if new.shared_space_id is distinct from account_space then
    raise exception 'Transaction scope must match its account';
  end if;

  if account_space is null and account_owner <> new.owner_id then
    raise exception 'Private transaction must belong to account owner';
  end if;

  if account_space is not null and not public.is_space_member(account_space) then
    raise exception 'Not a member of the account family';
  end if;

  return new;
end;
$$;
drop trigger if exists validate_transaction_account_scope on public.transactions;
create trigger validate_transaction_account_scope
before insert or update of account_id, shared_space_id, owner_id
on public.transactions
for each row execute function public.validate_transaction_account_scope();

create or replace function public.create_family(p_name text)
returns jsonb
language plpgsql security definer
set search_path = public
as $$
declare new_space uuid; invite text;
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  if length(trim(coalesce(p_name, ''))) < 2 then raise exception 'Family name is required'; end if;

  insert into public.shared_spaces(name, owner_id)
  values (trim(p_name), auth.uid())
  returning id into new_space;

  insert into public.shared_space_members(space_id, user_id, role)
  values (new_space, auth.uid(), 'owner')
  on conflict (space_id, user_id) do nothing;

  -- Existing financial accounts of the creator become family accounts.
  update public.accounts set shared_space_id = new_space, updated_at = now()
  where owner_id = auth.uid() and shared_space_id is null and deleted_at is null;

  update public.transactions tr set shared_space_id = new_space, updated_at = now()
  from public.accounts a
  where tr.account_id = a.id and a.shared_space_id = new_space
    and tr.owner_id = auth.uid() and tr.shared_space_id is null;

  update public.finance_records set shared_space_id = new_space, updated_at = now()
  where owner_id = auth.uid() and shared_space_id is null and deleted_at is null;

  update public.tasks set shared_space_id = new_space, updated_at = now()
  where owner_id = auth.uid() and category = 'shared' and shared_space_id is null and deleted_at is null;

  invite := upper(substr(md5(gen_random_uuid()::text || clock_timestamp()::text), 1, 10));
  insert into public.family_invites(space_id, code, created_by, expires_at)
  values (new_space, invite, auth.uid(), now() + interval '14 days');

  return jsonb_build_object('space_id', new_space, 'family_name', trim(p_name), 'invite_code', invite);
end;
$$;

create or replace function public.create_family_invite(p_space_id uuid, p_expires_in_days integer default 14)
returns text
language plpgsql security definer
set search_path = public
as $$
declare invite text;
begin
  if not exists (
    select 1 from public.shared_spaces
    where id = p_space_id and owner_id = auth.uid()
  ) then raise exception 'Only the family owner can create invitations'; end if;

  if p_expires_in_days < 1 or p_expires_in_days > 30 then
    raise exception 'Invitation expiry must be between 1 and 30 days';
  end if;

  invite := upper(substr(md5(gen_random_uuid()::text || clock_timestamp()::text), 1, 10));
  insert into public.family_invites(space_id, code, created_by, expires_at)
  values (p_space_id, invite, auth.uid(), now() + make_interval(days => p_expires_in_days));
  return invite;
end;
$$;

create or replace function public.join_family(p_code text)
returns uuid
language plpgsql security definer
set search_path = public
as $$
declare invite_row public.family_invites%rowtype;
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;

  select * into invite_row
  from public.family_invites
  where code = upper(trim(coalesce(p_code, '')))
    and expires_at > now() and uses < max_uses
  for update;

  if not found then raise exception 'Invalid or expired family invitation'; end if;

  insert into public.shared_space_members(space_id, user_id, role)
  values (invite_row.space_id, auth.uid(), 'member')
  on conflict (space_id, user_id) do nothing;

  -- The selected product rule is that each member's existing financial accounts
  -- join the family when they accept the invitation.
  update public.accounts set shared_space_id = invite_row.space_id, updated_at = now()
  where owner_id = auth.uid() and shared_space_id is null and deleted_at is null;

  update public.transactions tr set shared_space_id = invite_row.space_id, updated_at = now()
  from public.accounts a
  where tr.account_id = a.id and a.shared_space_id = invite_row.space_id
    and tr.owner_id = auth.uid() and tr.shared_space_id is null;

  update public.finance_records set shared_space_id = invite_row.space_id, updated_at = now()
  where owner_id = auth.uid() and shared_space_id is null and deleted_at is null;

  update public.tasks set shared_space_id = invite_row.space_id, updated_at = now()
  where owner_id = auth.uid() and category = 'shared' and shared_space_id is null and deleted_at is null;

  update public.family_invites set uses = uses + 1 where id = invite_row.id;
  return invite_row.space_id;
end;
$$;

revoke all on function public.create_family(text) from public;
revoke all on function public.create_family_invite(uuid, integer) from public;
revoke all on function public.join_family(text) from public;
grant execute on function public.create_family(text) to authenticated;
grant execute on function public.create_family_invite(uuid, integer) to authenticated;
grant execute on function public.join_family(text) to authenticated;


create or replace function public.get_my_families()
returns table(space_id uuid, family_name text, member_role text)
language sql stable security definer
set search_path = public
as $$
  select s.id, s.name, m.role
  from public.shared_space_members m
  join public.shared_spaces s on s.id = m.space_id
  where m.user_id = auth.uid()
  order by case when m.role = 'owner' then 0 else 1 end, s.created_at;
$$;
revoke all on function public.get_my_families() from public;
grant execute on function public.get_my_families() to authenticated;
