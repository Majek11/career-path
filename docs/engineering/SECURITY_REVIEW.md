# Focused security review · 2026-12-17

Scope: source and migration review for the private beta stabilization changes, including identity, application authorization, database functions, suppression, backups and ingress. This is not a penetration test or legal compliance opinion. Docker/Linux and production ingress review remain blocked by unavailable infrastructure.

## Findings and remediation

### Spring dependency advisories

Sprint 03 had three Framework 6.2.x findings. Boot 4.2.0's managed graph resolves Framework 7.1.x, Security 7.2.x, Jackson 3.1.x and Tomcat 11. OSV query of 61 public Maven coordinates covering all 64 packaged jars completed on 2026-12-17 with no findings returned. `npm audit --omit=dev --audit-level=high` found zero production dependency vulnerabilities. This does not cover OS packages, container layers, CI actions or source-level defects; image scanning remains blocked.

### Database SECURITY DEFINER routines

Reviewed every `SECURITY DEFINER` routine in V3, V6, V8, V9 and V10. Functions use a fixed `pg_catalog, public` or `pg_catalog, public, extensions` search path and qualify sensitive table/extension calls. Direct application entry for account retirement is a narrowly scoped routine: the API checks current password and signs a short-lived, single-use command; the function verifies HMAC, expiry and nonce before deactivation/deletion. The API cannot read keyrings or directly delete accounts. The migration account owns routines in a correctly initialized deployment; owner identity on Docker Compose remains unverified.

Review identified that V3 `track_stage` and V6 `log_outreach` were trigger-only SECURITY DEFINER routines but inherited PUBLIC EXECUTE. V11 revokes PUBLIC execution on those and all SECURITY DEFINER helpers that should only run through triggers or owner paths. A PostgreSQL test now checks that PUBLIC has no execute privilege on any SECURITY DEFINER routine. Local pre-V11 metadata showed the trigger functions had PUBLIC EXECUTE, confirming the defect; migration and regression execution are recorded in Sprint 04.

V10 ledger triggers only append UUID/timestamp deletion records and reject update/delete. Runtime has no direct ledger access. A migration-owner only export/reconciliation command encrypts UUID tombstones. This command remains operator-controlled; deletion-to-export gaps can resurrect a deleted account from an older restore and therefore block production.

### Authentication, sessions and ingress

Password storage uses Spring's adaptive PBKDF2 encoder. Signup is invitation-bound, expiry/revocation/single-use is enforced by one conditional update, and login/logout use server sessions. Session ID rotation is explicitly tested; logout invalidates the session. CSRF is required for writes. Cookie policy is HttpOnly, SameSite=Lax, Secure in deployment. Local HTTPS/proxy tests from Sprint 03 passed but do not establish production TLS behavior.

Authentication throttling is process-local (20 auth attempts per observed IP/minute, bounded map). It ignores forwarding headers unless the direct peer exactly matches `TRUSTED_PROXY`, then consumes one validated X-Real-IP. The sample proxy replaces forwarding headers and limits body size. Do not scale multiple API instances or trust any proxy path until deployed configuration is reviewed. Restart resets counters; this is a documented topology limitation, not a distributed rate limit.

Spring Boot Actuator exposes only health. Readiness checks the application and database, with details hidden; `/actuator/health/**` returns no credentials, contact data or dependency detail. Compose waits for API readiness before starting the web container. This configuration passed MockMvc only; container health command timing and proxy behavior remain unverified.

### Ownership, input and response handling

Controllers resolve the authenticated account for owned reads/writes; cross-owner access returns 404. Composite foreign keys and triggers constrain company/contact/opportunity relationships and append-only histories. Queries use bound JDBC parameters. User URLs are parsed/validated and not fetched automatically. Request JSON document/string/depth limits and servlet form limits are configured; request DTOs impose field-specific bounds. Error responses omit stack/message detail. No message bodies, passwords, session IDs or provider responses are intentionally logged. Full production log/ingress capture review is blocked.

### Suppression and minimization

Sprint 03 used owner UUID as a SHA-256 salt, which is predictable and not secret. V8 adds versioned HMAC-SHA256 keyrings; migration startup provisions keys idempotently and verifies version/value consistency. The API receives no suppression key. Normalized email and LinkedIn profile fingerprints are keyed per account and identity type. Existing version-0 email/profile suppression matches remain recognized during transition; old name-only fingerprints are retained but deliberately not matched because same-company names can collide. New blocked-contact suppression does not use name alone. The workspace explains that blocking survives contact removal, while account deletion removes live suppression; backup retention and reconciliation apply.

Key rotation must add a version, deploy a migration-aware writer, rekey rows, verify reads using current and retained versions, then retire old secrets only after all backups that require them expire. Loss of the HMAC key prevents matching/rotation of records; key recovery is mandatory. A cryptographic collision is assumed negligible for HMAC-SHA256. Suppression is account-scoped.

### Secrets, roles and database

Compose provisions `career_migrator` separately from `career_runtime`. API startup rejects migration variables, requires runtime identity and verifies key readiness and selected privilege constraints. Migration environment is short-lived. PostgreSQL has no published host port. The existing-volume conversion script demotes the old owner and reassigns objects; neither that script nor fresh Compose role bootstrap has been executed under Docker here. Application history trigger protections are retained. Local direct PostgreSQL tests verified runtime cannot directly delete accounts and cannot read keyrings.

The Compose database is on an internal Compose network without a published port. TLS to PostgreSQL is not configured for this single-host network. Use private host networking/firewall and enable database TLS if network boundaries or managed databases require it. Do not expose PostgreSQL publicly.

## Evidence commands

```powershell
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
$env:MAVEN_REPOSITORY=(Join-Path (Get-Location) 'build/m2')
node scripts/audit-runtime.mjs
npm.cmd --prefix frontend audit --omit=dev --audit-level=high
```

Database and browser evidence and blocked categories are in [Sprint 04](sprints/SPRINT_04.md). Local owner-role inspection is not evidence of production Compose ownership.
