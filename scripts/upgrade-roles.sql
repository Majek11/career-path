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
reassign owned by career to career_migrator;
alter database career owner to career_migrator;
alter role career nosuperuser nocreatedb nocreaterole nologin;
revoke create on schema public from public;
