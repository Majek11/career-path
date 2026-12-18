\set ON_ERROR_STOP on
\getenv migration_password MIGRATION_PASSWORD
\getenv runtime_password RUNTIME_PASSWORD
\getenv bootstrap_password DB_BOOTSTRAP_PASSWORD
select exists(select from pg_roles where rolname='postgres') as has_postgres \gset
\if :has_postgres
alter role postgres login superuser password :'bootstrap_password';
\else
create role postgres login superuser password :'bootstrap_password';
\endif
select exists(select from pg_roles where rolname='career_migrator') as has_migrator \gset
\if :has_migrator
alter role career_migrator login nosuperuser nocreatedb nocreaterole password :'migration_password';
\else
create role career_migrator login nosuperuser nocreatedb nocreaterole password :'migration_password';
\endif
select exists(select from pg_roles where rolname='career_runtime') as has_runtime \gset
\if :has_runtime
alter role career_runtime login nosuperuser nocreatedb nocreaterole password :'runtime_password';
\else
create role career_runtime login nosuperuser nocreatedb nocreaterole password :'runtime_password';
\endif
grant connect on database career to career_migrator,career_runtime;
do $ownership$
declare
 item record;
 object_kind text;
begin
 alter schema public owner to career_migrator;

 for item in
  select c.relkind,c.relname
  from pg_class c
  join pg_namespace n on n.oid=c.relnamespace
  where n.nspname='public'
   and c.relowner=(select oid from pg_roles where rolname='career')
   and c.relkind in ('r','p','v','m','f','S')
   and not exists (
    select from pg_depend d
    where d.classid='pg_class'::regclass and d.objid=c.oid and d.deptype='e'
   )
 loop
  object_kind := case item.relkind
   when 'v' then 'VIEW'
   when 'm' then 'MATERIALIZED VIEW'
   when 'f' then 'FOREIGN TABLE'
   when 'S' then 'SEQUENCE'
   else 'TABLE'
  end;
  execute format('alter %s %I.%I owner to career_migrator',object_kind,'public',item.relname);
 end loop;

 for item in
  select p.prokind,p.proname,pg_get_function_identity_arguments(p.oid) as arguments
  from pg_proc p
  join pg_namespace n on n.oid=p.pronamespace
  where n.nspname='public'
   and p.proowner=(select oid from pg_roles where rolname='career')
   and not exists (
    select from pg_depend d
    where d.classid='pg_proc'::regclass and d.objid=p.oid and d.deptype='e'
   )
 loop
  object_kind := case when item.prokind='p' then 'PROCEDURE' else 'FUNCTION' end;
  execute format(
   'alter %s %I.%I(%s) owner to career_migrator',
   object_kind,'public',item.proname,item.arguments
  );
 end loop;

 for item in
  select t.typname
  from pg_type t
  join pg_namespace n on n.oid=t.typnamespace
  where n.nspname='public'
   and t.typowner=(select oid from pg_roles where rolname='career')
   and t.typtype in ('d','e','r','m')
   and not exists (
    select from pg_depend d
    where d.classid='pg_type'::regclass and d.objid=t.oid and d.deptype='e'
   )
 loop
  execute format('alter type %I.%I owner to career_migrator','public',item.typname);
 end loop;
end
$ownership$;
alter database career owner to career_migrator;
revoke create on schema public from public;
\setenv PGPASSWORD :bootstrap_password
\connect career postgres 127.0.0.1 5432
select current_user,session_user,rolsuper from pg_roles where rolname=current_user;
alter role career nosuperuser nocreatedb nocreaterole nologin;
\unsetenv PGPASSWORD
