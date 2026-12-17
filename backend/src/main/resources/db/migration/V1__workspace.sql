create table accounts(
 id uuid primary key default gen_random_uuid(),
 email varchar(254) unique not null check(email=lower(trim(email)) and position('@' in email)>1),
 password_hash text not null,
 active boolean not null default true
);
create table invitations(
 digest char(64) primary key,
 email varchar(254) not null,
 expires timestamptz not null,
 used timestamptz
);
create table profiles(
 owner uuid primary key references accounts on delete cascade,
 body jsonb not null check(jsonb_typeof(body)='object'
 and coalesce(trim(body->>'firstName'),'')<>'' and coalesce(trim(body->>'lastName'),'')<>''
 and (body->>'years')::int between 0 and 80)
);
create table employment(
 owner uuid references profiles on delete cascade,
 ordinal int,
 primary key(owner,ordinal),
 company varchar(150) not null check(trim(company)<>''),
 position varchar(150) not null check(trim(position)<>''),
 started date not null,
 ended date,
 ongoing boolean not null,
 description varchar(4000),
 check((ongoing and ended is null) or (not ongoing and ended is not null and ended>=started))
);
create table preferences(
 owner uuid primary key references accounts on delete cascade,
 body jsonb not null check(coalesce(trim(body->>'titles'),'')<>'' and
 coalesce(body->>'mode','') in ('REMOTE','HYBRID','ONSITE','ANY') and
 ((body->>'salary' is null and body->>'currency' is null) or
 (body->>'salary' is not null and (body->>'salary')::bigint>0 and coalesce(body->>'currency','') ~ '^[A-Z]{3}$')))
);
create table companies(
 id uuid primary key default gen_random_uuid(),
 owner uuid not null references accounts on delete cascade,
 name varchar(150) not null check(trim(name)<>''),
 domain varchar(253) not null check(domain=lower(domain) and domain like '%.%'),
 website varchar(500) not null,
 industry varchar(150), location varchar(150), reason varchar(4000), notes varchar(4000),
 status text not null check(status in ('DISCOVERED','RESEARCHING','INTERESTED','NOT_INTERESTED','ARCHIVED')),
 unique(owner,domain)
);
create index company_status on companies(owner,status);
create table contacts(
 id uuid primary key default gen_random_uuid(),
 company uuid not null references companies on delete cascade,
 name varchar(150) not null check(trim(name)<>''),
 title varchar(150), linkedin varchar(500), email varchar(254),
 source varchar(150) not null check(trim(source)<>''),
 verification text not null default 'UNVERIFIED' check(verification in ('UNVERIFIED','INVALID')),
 preference text not null check(preference in ('UNKNOWN','EMAIL','LINKEDIN')),
 blocked boolean not null, notes varchar(4000)
);
create index contact_company on contacts(company);
create function touch() returns trigger language plpgsql as $$
begin new.updated_at=now(); return new; end $$;
do $$
declare t text;
begin
 foreach t in array array['accounts','invitations','profiles','employment','preferences','companies','contacts'] loop
 execute format('alter table %I add created_at timestamptz not null default now(), add updated_at timestamptz not null default now()',t);
 execute format('create trigger modified before update on %I for each row execute function touch()',t);
 end loop;
end $$;
