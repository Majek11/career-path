-- Keep suppression decisions without using public identifiers as the key.
create schema extensions;
create extension pgcrypto with schema extensions;
revoke all on schema extensions from public, career_runtime;

alter table public.suppression add column key_version smallint not null default 0;
alter table public.suppression drop constraint suppression_pkey;
alter table public.suppression add primary key(owner,key_version,fingerprint);

create table public.suppression_keyring(
 version smallint primary key check(version>0),
 secret bytea not null check(octet_length(secret)>=32),
 created_at timestamptz not null default now()
);
create table public.account_action_keyring(
 version smallint primary key check(version>0),
 secret bytea not null check(octet_length(secret)>=32),
 created_at timestamptz not null default now()
);
create table public.retirement_nonces(
 nonce uuid primary key,
 expires bigint not null
);
revoke all on public.suppression_keyring,public.account_action_keyring,public.retirement_nonces from public,career_runtime;

drop trigger contact_policy on public.contacts;
drop function public.enforce_contact();
drop function public.contact_keys(public.contacts);

create function public.contact_keys(c public.contacts)
returns table(key_version smallint,fingerprint bytea)
language sql security definer set search_path=pg_catalog,public,extensions as $$
 with identifiers(kind,value) as (
  select 'email',nullif(lower(trim(c.email)),'')
  union all
  select 'profile',nullif(rtrim(regexp_replace(lower(trim(c.linkedin)),'^https://(www[.])?linkedin[.]com/in/',''),'/'),'')
 ), candidates as (
  -- Version 0 reads old v6 fingerprints. Name identity is intentionally excluded.
  select 0::smallint as key_version,extensions.digest(convert_to(c.owner::text||':'||kind||':'||value,'UTF8'),'sha256') as fingerprint
  from identifiers where value is not null
  union all
  select k.version,extensions.hmac(convert_to(c.owner::text||':'||kind||':'||value,'UTF8'),k.secret,'sha256')
  from identifiers cross join public.suppression_keyring k where value is not null
 ) select * from candidates
$$;
revoke all on function public.contact_keys(public.contacts) from public,career_runtime;

create function public.contact_hmac_keys(c public.contacts)
returns table(key_version smallint,fingerprint bytea)
language sql security definer set search_path=pg_catalog,public,extensions as $$
 with identifiers(kind,value) as (
  select 'email',nullif(lower(trim(c.email)),'')
  union all
  select 'profile',nullif(rtrim(regexp_replace(lower(trim(c.linkedin)),'^https://(www[.])?linkedin[.]com/in/',''),'/'),'')
 )
 select k.version,extensions.hmac(convert_to(c.owner::text||':'||i.kind||':'||i.value,'UTF8'),k.secret,'sha256')
 from identifiers i cross join public.suppression_keyring k where i.value is not null
$$;
revoke all on function public.contact_hmac_keys(public.contacts) from public,career_runtime;

create function public.enforce_contact() returns trigger language plpgsql security definer set search_path=pg_catalog,public,extensions as $$
begin
 select owner into strict new.owner from public.companies where id=new.company;
 new.email=nullif(lower(trim(new.email)),'');
 new.linkedin=nullif(trim(new.linkedin),'');
 if tg_op='UPDATE' and old.blocked then new.blocked=true; end if;
 if exists(select from public.suppression s join public.contact_keys(new) k using(key_version,fingerprint) where s.owner=new.owner) then
  new.blocked=true;
 end if;
 if new.blocked then
  insert into public.suppression(owner,key_version,fingerprint)
   select new.owner,key_version,fingerprint from public.contact_hmac_keys(new) on conflict do nothing;
  if tg_op='UPDATE' then
   insert into public.suppression(owner,key_version,fingerprint)
    select old.owner,key_version,fingerprint from public.contact_hmac_keys(old) on conflict do nothing;
  end if;
 end if;
 if tg_op='UPDATE' and (new.email,new.linkedin,new.preference,new.blocked,new.verification,new.name) is distinct from
 (old.email,old.linkedin,old.preference,old.blocked,old.verification,old.name) then
  update public.conversations set recipient=case channel when 'EMAIL' then new.email else new.linkedin end,
   review=case when new.blocked then 'DISCARDED' when review='APPROVED' then 'DRAFT' else review end,
   next_follow_up=case when new.blocked then null else next_follow_up end,event='CONTACT_CHANGED'
   where contact=new.id and not archived;
 end if;
 return new;
end $$;
revoke all on function public.enforce_contact() from public,career_runtime;
create trigger contact_policy before insert or update on public.contacts for each row execute function public.enforce_contact();

create function public.rekey_suppression() returns void language sql security definer set search_path=pg_catalog,public as $$
 insert into public.suppression(owner,key_version,fingerprint)
 select c.owner,k.key_version,k.fingerprint from public.contacts c cross join lateral public.contact_hmac_keys(c) k
 where c.blocked on conflict do nothing
$$;
revoke all on function public.rekey_suppression() from public,career_runtime;

drop function public.retire_account(uuid,boolean);
create function public.retire_account(target uuid, erase boolean, key_version smallint, expires bigint, nonce uuid, signature bytea)
returns void language plpgsql security definer set search_path=pg_catalog,public,extensions as $$
declare secret bytea; payload text;
begin
 select k.secret into strict secret from public.account_action_keyring k where k.version=key_version;
 if expires < extract(epoch from clock_timestamp())::bigint or expires > extract(epoch from clock_timestamp())::bigint+120 then
  raise insufficient_privilege using message='invalid authorization';
 end if;
 payload=key_version::text||'|'||target::text||'|'||erase::text||'|'||expires::text||'|'||nonce::text;
 if extensions.hmac(convert_to(payload,'UTF8'),secret,'sha256') is distinct from signature then
  raise insufficient_privilege using message='invalid authorization';
 end if;
 insert into public.retirement_nonces(nonce,expires) values(nonce,expires);
 delete from public.retirement_nonces where expires < extract(epoch from clock_timestamp())::bigint-86400;
 update public.accounts set active=false where id=target and active;
 if not found then raise insufficient_privilege using message='invalid authorization'; end if;
 delete from public.invitations where email=(select email from public.accounts where id=target);
 if erase then delete from public.accounts where id=target; end if;
end $$;
revoke all on function public.retire_account(uuid,boolean,smallint,bigint,uuid,bytea) from public;

create function public.security_keys_ready() returns boolean language sql stable security definer set search_path=pg_catalog,public as $$
 select exists(select from public.suppression_keyring) and exists(select from public.account_action_keyring)
$$;
revoke all on function public.security_keys_ready() from public;

do $$ begin
 if exists(select from pg_roles where rolname='career_runtime') then
  grant execute on function public.retire_account(uuid,boolean,smallint,bigint,uuid,bytea) to career_runtime;
  grant execute on function public.security_keys_ready() to career_runtime;
 end if;
end $$;
