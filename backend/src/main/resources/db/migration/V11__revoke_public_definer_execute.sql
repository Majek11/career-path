-- Trigger routines execute through their owning triggers; the runtime role does not call them directly.
revoke execute on function public.log_outreach() from public;
revoke execute on function public.track_stage() from public;

-- SECURITY DEFINER helpers are only callable by the explicitly granted runtime paths.
revoke execute on function public.contact_hmac_keys(public.contacts) from public;
revoke execute on function public.contact_keys(public.contacts) from public;
revoke execute on function public.enforce_contact() from public;
revoke execute on function public.protect_account_deletion_ledger() from public;
revoke execute on function public.record_account_deletion() from public;
revoke execute on function public.rekey_suppression() from public;
