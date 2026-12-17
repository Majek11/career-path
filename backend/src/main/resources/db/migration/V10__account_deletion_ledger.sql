-- UUID-only tombstones allow an older encrypted backup to be reconciled.
create table public.account_deletion_ledger(
 account uuid primary key,
 deleted_at timestamptz not null default clock_timestamp()
);
revoke all on public.account_deletion_ledger from public,career_runtime;

create function public.record_account_deletion() returns trigger
language plpgsql security definer set search_path=pg_catalog,public as $$
begin
 insert into public.account_deletion_ledger(account) values(old.id) on conflict do nothing;
 return old;
end $$;
revoke all on function public.record_account_deletion() from public,career_runtime;
create trigger account_deletion_record before delete on public.accounts
 for each row execute function public.record_account_deletion();

create function public.protect_account_deletion_ledger() returns trigger
language plpgsql security definer set search_path=pg_catalog,public as $$
begin
 raise insufficient_privilege using message='deletion ledger is append only';
end $$;
revoke all on function public.protect_account_deletion_ledger() from public,career_runtime;
create trigger account_deletion_immutable before update or delete on public.account_deletion_ledger
 for each row execute function public.protect_account_deletion_ledger();
