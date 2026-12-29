-- Transfers are represented by two linked ledger rows.
-- transfer_out decreases the source account; transfer_in increases the destination.
alter table public.transactions
  add column if not exists transfer_group_id uuid;

alter table public.transactions
  drop constraint if exists transactions_transaction_type_check;

alter table public.transactions
  add constraint transactions_transaction_type_check
  check (transaction_type in ('income', 'expense', 'transfer_out', 'transfer_in'));

create index if not exists idx_transactions_transfer_group
  on public.transactions(transfer_group_id)
  where transfer_group_id is not null;
