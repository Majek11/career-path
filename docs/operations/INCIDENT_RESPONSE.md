# Security incident response (draft)

**Draft for human review before private beta.** Name the incident lead, backups, legal/privacy contact and user notification owner before use.

1. **Triage and contain:** record when/how detected; preserve access-controlled logs and timestamps; disable invitations and, when needed, isolate the affected service or revoke ingress. Do not delete evidence or copy personal payloads into tickets.
2. **Protect credentials:** rotate affected DB/runtime, operator, session-signing and provider credentials through their intended owners. Rotate suppression/account-action keys only with the documented versioned-key migration and recovery plan. Revoke sessions after suspected session compromise.
3. **Scope:** identify affected accounts, records, backups and time window from minimal metadata. Treat restored copies and exported backups as affected until reconciled. Do not make unsupported claims about data access.
4. **Recover:** restore to isolation, patch or reconfigure, run migrations and deletion reconciliation, verify authorization and user-visible behavior, then have a second operator review before reopening.
5. **Communicate:** the incident lead determines required internal, user, regulator or partner communications with qualified counsel, based on applicable obligations. This draft does not establish legal deadlines or compliance.
6. **Learn:** preserve a sanitized timeline, root cause, impact, decisions and follow-up owners. Remove temporary access and secrets, then test corrective controls.

Never send outreach from this product in response to an incident. Keep incident records access-controlled and retention-limited.
