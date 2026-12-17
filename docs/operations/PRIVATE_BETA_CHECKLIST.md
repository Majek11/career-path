# Private beta readiness checklist

**Draft policy and operational checklist — human and legal review required.** Technical controls do not establish legal compliance.

## Draft policies

- **Purpose and acceptable use:** private job-search workspace for a user's own professional profile, company research and manually recorded contacts. No bulk collection, scraping, automated applications or unsolicited message delivery. Users review and export drafts themselves.
- **Data retention:** retain account workspace while active. Deactivation blocks login but retains records until deletion. Account deletion cascades user-owned content and sessions; UUID-only suppression/deletion operational records may remain in protected backups for the documented backup retention window. Define an approved maximum retention period before real beta data.
- **Privacy:** collect only fields needed for the workspace. Explain that professional contact data may be user-entered. No live enrichment provider is enabled. Identify hosting, subprocessors, access, backup region, user rights and incident channel before inviting non-founder users.
- **Contact blocking:** blocking suppresses normalized email and professional profile identifiers in the user's workspace. Removing a blocked contact does not remove its suppression fingerprint. Same-company name alone is not a suppression key. Account deletion removes that account's suppression rows from live data; backup copies require expiry/reconciliation.
- **Deletion:** password-confirmed DELETE cascades account data and invalidates current session. Deactivation retains workspace content and can be reversed only by an operator policy. User-facing copy must state the backup delay and out-of-band deletion reconciliation behavior.
- **Incident handling:** follow [incident response](INCIDENT_RESPONSE.md); assign a human incident lead and communications/legal contacts.

## Operational gates

- [ ] Review policy drafts with accountable product owner and qualified counsel.
- [ ] Decide retention periods, backup expiry, deletion SLA and recovery objectives.
- [ ] Complete Linux CI, Docker image/Compose, Testcontainers and container scan.
- [ ] Verify fresh and existing-volume migrations, least-privilege runtime and failed-migration behavior.
- [ ] Verify HTTPS ingress, secure cookies, proxy trust, request limits and caching.
- [ ] Complete encrypted backup, isolated restore, deletion reconciliation and measured recovery drill.
- [ ] Test two invited users through onboarding, contact, opportunity, outreach export, manual activity, follow-up, deletion and cross-user denial.
- [ ] Establish support, incident contacts, secret custody, certificate renewal and backup monitoring.

No public registration, external provider execution, outbound mail or production deployment is authorized by this checklist.
