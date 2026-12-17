-- Avoid ambiguity between the signed expiry parameter and nonce table column.
drop function public.retire_account(uuid,boolean,smallint,bigint,uuid,bytea);
create function public.retire_account(target uuid, erase boolean, key_version smallint, expires_at bigint, nonce uuid, signature bytea)
returns void language plpgsql security definer set search_path=pg_catalog,public,extensions as $$
declare secret bytea; payload text;
begin
 select k.secret into strict secret from public.account_action_keyring k where k.version=key_version;
 if expires_at < extract(epoch from clock_timestamp())::bigint or expires_at > extract(epoch from clock_timestamp())::bigint+120 then
  raise insufficient_privilege using message='invalid authorization';
 end if;
 payload=key_version::text||'|'||target::text||'|'||erase::text||'|'||expires_at::text||'|'||nonce::text;
 if extensions.hmac(convert_to(payload,'UTF8'),secret,'sha256') is distinct from signature then
  raise insufficient_privilege using message='invalid authorization';
 end if;
 insert into public.retirement_nonces(nonce,expires) values(nonce,expires_at);
 delete from public.retirement_nonces n where n.expires < extract(epoch from clock_timestamp())::bigint-86400;
 update public.accounts set active=false where id=target and active;
 if not found then raise insufficient_privilege using message='invalid authorization'; end if;
 delete from public.invitations where email=(select email from public.accounts where id=target);
 if erase then delete from public.accounts where id=target; end if;
end $$;
revoke all on function public.retire_account(uuid,boolean,smallint,bigint,uuid,bytea) from public;
do $$ begin
 if exists(select from pg_roles where rolname='career_runtime') then
  grant execute on function public.retire_account(uuid,boolean,smallint,bigint,uuid,bytea) to career_runtime;
 end if;
end $$;
