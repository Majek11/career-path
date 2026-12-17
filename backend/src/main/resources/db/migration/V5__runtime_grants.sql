-- The Compose initializer provisions the restricted role before migrations.
revoke create on schema public from public;
do $$
begin
 if exists(select from pg_roles where rolname='career_runtime') then
 grant usage on schema public to career_runtime;
 grant select on accounts,invitations,profiles,employment,preferences,companies,contacts,boards,
 opportunities,applications,application_contacts,transitions to career_runtime;
 grant insert(email,password_hash) on accounts to career_runtime;
 grant update(used) on invitations to career_runtime;
 grant insert,update on profiles,preferences,companies,contacts,boards,opportunities,applications to career_runtime;
 grant insert,delete on employment,application_contacts to career_runtime;
 grant delete on contacts to career_runtime;
 end if;
end $$;
