-- Match the restricted application role provisioned by scripts/runtime.sql.
-- The Testcontainers bootstrap login owns the disposable database and creates this role
-- before Spring's automatic Flyway initialization applies V1 through the current schema.
create role career_runtime login nosuperuser nocreatedb nocreaterole password 'synthetic-runtime-password';
