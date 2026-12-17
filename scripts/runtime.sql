\set ON_ERROR_STOP on
\getenv runtime_password RUNTIME_PASSWORD
\getenv migration_password MIGRATION_PASSWORD
create role career_migrator login nosuperuser nocreatedb nocreaterole password :'migration_password';
create role career_runtime login nosuperuser nocreatedb nocreaterole password :'runtime_password';
alter database career owner to career_migrator;
revoke create on schema public from public;
grant connect on database career to career_migrator,career_runtime;
