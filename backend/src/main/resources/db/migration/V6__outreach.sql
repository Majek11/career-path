alter table companies add unique(owner,id);
alter table contacts
 add owner uuid,
 add role text not null default 'OTHER' check(role in ('RECRUITER','TALENT_ACQUISITION','HUMAN_RESOURCES','ENGINEERING_MANAGER','TECHNICAL_LEAD','HEAD_OF_ENGINEERING','CTO','OTHER')),
 add relevance varchar(1000), add evidence varchar(1000), add observed date,
 add provenance text not null default 'USER' check(provenance='USER');
update contacts t set owner=c.owner from companies c where c.id=t.company;
alter table contacts alter owner set not null,
 add foreign key(owner,company) references companies(owner,id) on delete cascade;
create function profile_key(url text) returns text language sql immutable strict as $$
 select nullif(rtrim(regexp_replace(lower(trim(url)),'^https://(www[.])?linkedin[.]com/in/',''),'/'),'')
$$;
-- Stop on preexisting duplicates rather than silently merge or discard evidence.
create unique index contact_email on contacts(owner,nullif(lower(trim(email)),''));
create unique index contact_profile on contacts(owner,profile_key(linkedin));
create table suppression(
 owner uuid references accounts on delete cascade,
 fingerprint bytea,
 created_at timestamptz not null default now(),
 primary key(owner,fingerprint)
);
create function contact_keys(c contacts) returns setof bytea language sql immutable as $$
 select sha256(convert_to(c.owner::text||':'||key,'UTF8')) from unnest(array[
 'email:'||nullif(lower(trim(c.email)),''),
 'profile:'||profile_key(c.linkedin),
 'name:'||c.company::text||':'||lower(regexp_replace(trim(c.name),'[[:space:]]+',' ','g'))
 ]) as key where key is not null
$$;

create table conversations(
 id uuid primary key default gen_random_uuid(),
 company uuid not null references companies on delete cascade,
 contact uuid, job uuid,
 foreign key(company,contact) references contacts(company,id) on delete set null (contact),
 foreign key(company,job) references opportunities(company,id),
 channel text not null check(channel in ('EMAIL','LINKEDIN')),
 recipient varchar(500),
 template text not null,
 subject varchar(200) not null check(trim(subject)<>''),
 body varchar(8000) not null check(trim(body)<>''),
 context varchar(2000),
 review text not null default 'DRAFT' check(review in ('DRAFT','APPROVED','EXPORTED','DISCARDED')),
 status text not null default 'NOT_CONTACTED' check(status in ('NOT_CONTACTED','CONTACTED','REPLIED','INTERESTED','DECLINED','CLOSED')),
 next_follow_up date, response varchar(4000),
 archived boolean not null default false,
 event text not null default 'CREATE',
 version bigint not null default 1,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create unique index one_thread on conversations(contact,job,channel) nulls not distinct where contact is not null and not archived and status not in ('CLOSED','DECLINED');
create index conversation_company on conversations(company,next_follow_up);
create table outreach_history(
 conversation uuid references conversations on delete cascade, version bigint,
 snapshot jsonb not null, primary key(conversation,version)
);
create function log_outreach() returns trigger language plpgsql security definer set search_path=pg_catalog,public as $$
begin
 insert into public.outreach_history values(new.id,new.version,to_jsonb(new));
 return new;
end $$;
create function outreach_revision() returns trigger language plpgsql as $$
begin
 new.version=old.version+1;
 new.updated_at=clock_timestamp();
 if new.contact is null and old.contact is not null then
 new.event='CONTACT_REMOVED';new.archived=true;new.next_follow_up=null;new.review='DISCARDED';new.recipient=null;
 end if;
 if new.review='APPROVED' and (new.body,new.subject,new.recipient,new.context) is distinct from (old.body,old.subject,old.recipient,old.context) then new.review='DRAFT'; end if;
 return new;
end $$;
create trigger revision before update on conversations for each row execute function outreach_revision();
create trigger snapshot after insert or update on conversations for each row execute function log_outreach();

create function enforce_contact() returns trigger language plpgsql security definer set search_path=pg_catalog,public as $$
begin
 select owner into strict new.owner from public.companies where id=new.company;
 new.email=nullif(lower(trim(new.email)),'');
 new.linkedin=nullif(trim(new.linkedin),'');
 if tg_op='UPDATE' and old.blocked then new.blocked=true; end if;
 if exists(select from public.suppression where owner=new.owner and fingerprint in (select public.contact_keys(new))) then
 new.blocked=true;
 end if;
 if new.blocked then
 insert into public.suppression(owner,fingerprint) select new.owner,public.contact_keys(new) on conflict do nothing;
 if tg_op='UPDATE' then
 insert into public.suppression(owner,fingerprint) select old.owner,public.contact_keys(old) on conflict do nothing;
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
create trigger contact_policy before insert or update on contacts for each row execute function enforce_contact();
update contacts set blocked=true where blocked;

-- Called after server-side ownership and password checks.
create function retire_account(target uuid, erase boolean) returns void language plpgsql security definer set search_path=pg_catalog,public as $$
begin
 update public.accounts set active=false where id=target;
 delete from public.invitations where email=(select email from public.accounts where id=target);
 if erase then delete from public.accounts where id=target; end if;
end $$;
revoke all on function retire_account(uuid,boolean) from public;
do $$
begin
 if exists(select from pg_roles where rolname='career_runtime') then
 grant select,insert,update on conversations to career_runtime;
 grant select on outreach_history to career_runtime;
 grant execute on function retire_account(uuid,boolean) to career_runtime;
 end if;
end $$;
