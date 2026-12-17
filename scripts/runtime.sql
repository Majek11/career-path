\set ON_ERROR_STOP on
\getenv runtime_password RUNTIME_PASSWORD
create role career_runtime login nosuperuser nocreatedb nocreaterole password :'runtime_password';
