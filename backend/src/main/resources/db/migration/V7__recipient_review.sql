-- An exported snapshot authorizes repeat copies only while its recipient is unchanged.
create function reset_export_review() returns trigger language plpgsql as $$
begin
 if new.review='EXPORTED' and
 (new.event='CONTACT_CHANGED' or
 (old.subject,old.body,old.recipient,old.context) is distinct from
 (new.subject,new.body,new.recipient,new.context)) then
 new.review='DRAFT';
 end if;
 return new;
end $$;
create trigger check_export before update on conversations for each row execute function reset_export_review();
update conversations v set review='DRAFT',event='REVIEW_RESET'
 where review='EXPORTED' and not archived and exists (
 select 1 from outreach_history h where h.conversation=v.id and h.snapshot->>'event'='CONTACT_CHANGED'
 and h.version > coalesce((select max(version) from outreach_history where conversation=v.id and snapshot->>'event'='EXPORT'),0)
 );
