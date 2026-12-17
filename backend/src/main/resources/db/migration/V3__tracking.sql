alter table invitations add revoked timestamptz;
alter table companies add version bigint not null default 1;
alter table contacts add version bigint not null default 1;
alter table profiles add version bigint not null default 1;
alter table preferences add version bigint not null default 1;
alter table contacts add unique(company,id);

create table boards(
 company uuid primary key references companies on delete cascade,
 source text not null check(source='GREENHOUSE'),
 token text not null check(token ~ '^[a-zA-Z0-9_-]{1,80}$'),
 state text not null default 'DISABLED', attempted timestamptz, version bigint not null default 1, synced timestamptz
);
create table opportunities(
 id uuid primary key default gen_random_uuid(),
 company uuid not null references companies on delete cascade,
 source text not null check(source in ('MANUAL','GREENHOUSE')),
 external_id varchar(200),
 posting jsonb not null check(coalesce(trim(posting->>'title'),'')<>''),
 availability text not null check(availability in ('OPEN','CLOSED','UNKNOWN')),
 archived boolean not null default false,
 first_seen timestamptz not null default now(),
 last_seen timestamptz not null default now(),
 synced timestamptz,
 version bigint not null default 1,
 unique(company,source,external_id),
 unique(company,id)
);
create index opportunities_page on opportunities(company,first_seen desc,id);
create table applications(
 job uuid primary key,
 company uuid not null,
 foreign key(company,job) references opportunities(company,id) on delete cascade,
 stage text not null check(stage in ('SAVED','PREPARING','APPLIED','SCREENING','INTERVIEWING','OFFER','REJECTED','WITHDRAWN')),
 applied date, method varchar(150), notes varchar(4000), action varchar(500), follow_up date,
 version bigint not null default 1,
 unique(company,job)
);
create table application_contacts(
 company uuid not null,job uuid not null,contact uuid not null,
 primary key(job,contact),
 foreign key(company,job) references applications(company,job) on delete cascade,
 foreign key(company,contact) references contacts(company,id) on delete cascade
);
create table transitions(
 job uuid references applications on delete cascade,
 version bigint, previous text, stage text not null, recorded timestamptz not null default now(),
 primary key(job,version)
);
create function track_stage() returns trigger language plpgsql security definer set search_path=pg_catalog,public as $$
begin
 if old.stage is distinct from new.stage then
 insert into public.transitions values(new.job,new.version,old.stage,new.stage,clock_timestamp());
 end if;
 return new;
end $$;
create trigger stage_history after insert or update on applications for each row execute function track_stage();
create function protect_history() returns trigger language plpgsql as $$
begin
 if tg_op='UPDATE' or exists(select from public.applications where job=old.job) then
 raise exception 'history is append only'; end if;
 return old;
end $$;
create trigger immutable before update or delete on transitions for each row execute function protect_history();
