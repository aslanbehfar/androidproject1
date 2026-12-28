-- LifeManager initial schema for Arianet BaaS (PostgreSQL).
-- Monetary values are stored as integer TOMAN to avoid floating-point rounding.
create extension if not exists pgcrypto;

create or replace function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.shared_spaces (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  owner_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.shared_space_members (
  space_id uuid not null references public.shared_spaces(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  role text not null default 'member' check (role in ('owner', 'member')),
  joined_at timestamptz not null default now(),
  primary key (space_id, user_id)
);

create or replace function public.is_space_member(target_space uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select target_space is not null and exists (
    select 1
    from public.shared_space_members m
    where m.space_id = target_space and m.user_id = auth.uid()
  );
$$;

create table if not exists public.categories (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  name text not null,
  kind text not null check (kind in ('income', 'expense')),
  icon text not null default '',
  color text not null default '',
  is_default boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.accounts (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  name text not null,
  account_type text not null default 'cash',
  opening_balance_toman bigint not null default 0,
  currency text not null default 'TOMAN',
  note text not null default '',
  is_archived boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

create table if not exists public.transactions (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  account_id uuid not null references public.accounts(id) on delete restrict,
  category_id uuid references public.categories(id) on delete set null,
  transaction_type text not null check (transaction_type in ('income', 'expense')),
  amount_toman bigint not null check (amount_toman > 0),
  title text not null,
  note text not null default '',
  occurred_at timestamptz not null default now(),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

create table if not exists public.tasks (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  title text not null,
  description text not null default '',
  category text not null default 'personal',
  priority text not null default 'normal' check (priority in ('low', 'normal', 'high', 'urgent')),
  status text not null default 'pending' check (status in ('pending', 'completed', 'cancelled')),
  assigned_to uuid references auth.users(id) on delete set null,
  due_at timestamptz,
  completed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

create table if not exists public.budgets (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  category_id uuid references public.categories(id) on delete set null,
  title text not null,
  limit_toman bigint not null check (limit_toman >= 0),
  period_start date not null,
  period_end date not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (period_end >= period_start)
);

create table if not exists public.debts (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  title text not null,
  person_name text not null default '',
  direction text not null check (direction in ('payable', 'receivable')),
  total_toman bigint not null check (total_toman >= 0),
  settled_toman bigint not null default 0 check (settled_toman >= 0),
  due_at timestamptz,
  note text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (settled_toman <= total_toman)
);

create table if not exists public.habits (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  title text not null,
  frequency text not null default 'daily',
  target_count integer not null default 1 check (target_count > 0),
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.goals (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  title text not null,
  description text not null default '',
  target_value numeric,
  current_value numeric not null default 0,
  target_date date,
  status text not null default 'active' check (status in ('active', 'completed', 'paused')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.vehicles (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  title text not null,
  make text not null default '',
  model text not null default '',
  model_year integer,
  plate_number text not null default '',
  current_odometer_km integer not null default 0,
  note text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.reminders (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  title text not null,
  body text not null default '',
  remind_at timestamptz not null,
  is_completed boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.events (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_space_id uuid references public.shared_spaces(id) on delete cascade,
  title text not null,
  event_type text not null default 'other',
  starts_at timestamptz not null,
  ends_at timestamptz,
  note text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_accounts_owner on public.accounts(owner_id);
create index if not exists idx_accounts_space on public.accounts(shared_space_id);
create index if not exists idx_transactions_owner_date on public.transactions(owner_id, occurred_at desc);
create index if not exists idx_transactions_account_date on public.transactions(account_id, occurred_at desc);
create index if not exists idx_transactions_space on public.transactions(shared_space_id);
create index if not exists idx_tasks_owner_due on public.tasks(owner_id, due_at);
create index if not exists idx_tasks_space_due on public.tasks(shared_space_id, due_at);
create index if not exists idx_reminders_owner_date on public.reminders(owner_id, remind_at);
create index if not exists idx_events_owner_date on public.events(owner_id, starts_at);

-- Updated-at triggers.
do $$
declare t text;
begin
  foreach t in array array[
    'profiles','shared_spaces','categories','accounts','transactions',
    'tasks','budgets','debts','habits','goals','vehicles','reminders','events'
  ] loop
    execute format('drop trigger if exists set_updated_at on public.%I', t);
    execute format(
      'create trigger set_updated_at before update on public.%I for each row execute function public.set_updated_at()',
      t
    );
  end loop;
end;
$$;

-- Row-level security.
alter table public.profiles enable row level security;
alter table public.shared_spaces enable row level security;
alter table public.shared_space_members enable row level security;

drop policy if exists "profiles_select_own" on public.profiles;
create policy "profiles_select_own" on public.profiles for select using (id = auth.uid());
drop policy if exists "profiles_insert_own" on public.profiles;
create policy "profiles_insert_own" on public.profiles for insert with check (id = auth.uid());
drop policy if exists "profiles_update_own" on public.profiles;
create policy "profiles_update_own" on public.profiles for update using (id = auth.uid()) with check (id = auth.uid());

drop policy if exists "spaces_select_members" on public.shared_spaces;
create policy "spaces_select_members" on public.shared_spaces for select
using (owner_id = auth.uid() or public.is_space_member(id));
drop policy if exists "spaces_insert_owner" on public.shared_spaces;
create policy "spaces_insert_owner" on public.shared_spaces for insert with check (owner_id = auth.uid());
drop policy if exists "spaces_update_owner" on public.shared_spaces;
create policy "spaces_update_owner" on public.shared_spaces for update
using (owner_id = auth.uid()) with check (owner_id = auth.uid());

drop policy if exists "members_select_self_or_member" on public.shared_space_members;
create policy "members_select_self_or_member" on public.shared_space_members for select
using (user_id = auth.uid() or public.is_space_member(space_id));
drop policy if exists "members_insert_by_space_owner" on public.shared_space_members;
create policy "members_insert_by_space_owner" on public.shared_space_members for insert
with check (exists (
  select 1 from public.shared_spaces s
  where s.id = space_id and s.owner_id = auth.uid()
));
drop policy if exists "members_delete_self_or_owner" on public.shared_space_members;
create policy "members_delete_self_or_owner" on public.shared_space_members for delete
using (
  user_id = auth.uid() or exists (
    select 1 from public.shared_spaces s
    where s.id = space_id and s.owner_id = auth.uid()
  )
);

do $$
declare t text;
begin
  foreach t in array array[
    'categories','accounts','transactions','tasks','budgets','debts',
    'habits','goals','vehicles','reminders','events'
  ] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('drop policy if exists "member_access" on public.%I', t);
    execute format(
      'create policy "member_access" on public.%I for all using (owner_id = auth.uid() and (shared_space_id is null or public.is_space_member(shared_space_id))) with check (owner_id = auth.uid() and (shared_space_id is null or public.is_space_member(shared_space_id)))',
      t
    );
  end loop;
end;
$$;

-- A profile row is created automatically after Arianet Auth sign-up.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.profiles (id, display_name)
  values (new.id, coalesce(new.raw_user_meta_data ->> 'display_name', ''))
  on conflict (id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
after insert on auth.users
for each row execute procedure public.handle_new_user();
