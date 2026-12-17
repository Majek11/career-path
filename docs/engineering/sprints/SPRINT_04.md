# Sprint 04 · Stabilization · 2026-12-17

## Decision

**Local evaluation: CONDITIONAL GO. Private beta deployment: NO-GO.** The supported-framework migration, backend/PostgreSQL regression suite, frontend production build, frontend production dependency audit, local HTTPS/proxy test and backup crypto unit check passed. A previous two-user browser run passed its test body, but the final runner exit was not verified and its final rerun did not complete. Docker engine, Linux CI, Testcontainers, container scan, production ingress and backup/recovery operations could not be exercised in this environment. Policy drafts need human/legal review. No production readiness claim is made.

No Monid or other external provider requests were made. No provider spend occurred ($0).

## Implemented

- Migrated Boot 3.5.16 / Framework 6.2 to Spring Boot 4.2.0 on Java 21. The packaged runtime resolved Spring Framework 7.1.0, Spring Security 7.2.0, Jackson 3.1.8, Tomcat 11.0.27, PostgreSQL JDBC 42.7.14 and Flyway 12.11.0. Test scope uses Testcontainers 2. No independent Spring/Jackson/Tomcat/PostgreSQL/Flyway versions are pinned.
- Preserved API routes and prior schema migration history. Added V8 keyring migration, V9 retirement routine correction, V10 UUID-only account deletion ledger and V11 PUBLIC privilege revocations on SECURITY DEFINER routines. V11 addresses the newly discovered PUBLIC EXECUTE grant on trigger-only routines.
- Separated migration and runtime credentials in Compose. Migration credentials and suppression HMAC key are scoped to the migration job. API startup rejects migration credential variables, requires the restricted `career_runtime` role and verifies runtime keyring readiness. Fresh initialization provisions distinct roles; `scripts/upgrade-roles.sql` upgrades existing older volumes. These Compose paths remain unexecuted.
- Added authenticated encrypted deletion ledger export/reconciliation CLI and encrypted PostgreSQL logical backup tooling, checksum sidecars, retention handling and isolated-database restore helper. Procedures and proposed RPO 24h / RTO 4h are documented; no restoration timing is asserted because Docker is unavailable. Account-delete tombstones carry UUID and timestamp only, outside user workspace data.
- Added offline backup-encryption round-trip and tamper tests. These validate the cryptographic file format helper only; they do not replace a database restore drill.
- Added deployment, backup/recovery, incident-response and private-beta policy drafts. Human/legal review remains outstanding.
- Made browser test base URL configurable to avoid a stale hard-coded second-user port. Test cleanup awaits its spawned API process. Existing local listener at port 3000 was left untouched.
- Added Spring Boot readiness health (`readinessState` plus database) with details hidden, and API/web Compose healthchecks. The health endpoint is unauthenticated and returns health state only. These settings are covered by a backend test; actual container health behavior remains blocked by Docker availability.

## Framework migration evidence

Boot 4 migration changed starter coordinates (`webmvc`, `flyway`, modular MVC/security tests), Jackson imports to `tools.jackson`, and Testcontainers PostgreSQL artifact. Existing omitted boolean JSON behavior is explicitly configured. Jackson 3 parsing changes were corrected in provider-fixture parsing. Session fixation testing exposed a change in effective filter behavior; login now explicitly changes the existing session ID, and regression verifies the new ID and logout invalidation.

Official migration guidance requires the Framework 7 / Servlet 6.1 baseline and describes Jackson 3/modular starters: [Spring Boot migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide). Boot 4.2.0 supports Java 21: [system requirements](https://docs.spring.io/spring-boot/system-requirements.html). Maven resolved and compiled the managed dependency graph on 2026-12-17. Rollback is a source revert to the Boot 3 checkpoint; V8–V11 schema changes are forward-only and must not be rolled back with the framework. Keep a verified backup before applying migrations in deployment.

## Database and API changes

Flyway now includes V8–V11 additions above. Runtime role cannot directly delete accounts, read signing keyrings or change immutable application/outreach history. Migration identity owns routines in intended Compose setup; local database owner metadata came from the synthetic test cluster and is not evidence of deployment role ownership. Account deletion records append-only UUID tombstones for old-backup reconciliation. Reconciliation is explicit and needs a ledger export after each deletion; this gap is a release blocker.

All previous API contracts are retained. New operator-only executable commands are `migrate`, `export-deletions <external-file>` and `reconcile-deletions <external-file>`. Migration requires `MIGRATION_USER`, `MIGRATION_PASSWORD`, versioned `SUPPRESSION_HMAC_KEY` and `ACCOUNT_RETIRE_KEY`. Deletion ledger commands require migration credentials and `BACKUP_ENCRYPTION_KEY`. The API must never receive migration credentials or suppression key. No contact/enrichment integration was enabled.

## Verification evidence

| Category | Result | Evidence |
|---|---|---|
| Sprint 00 provider probe | PASS | Compiled `probe/Probe.java` and `ProbeTest.java` from source with Java 21 and verified `build/gson.jar`; 126 synthetic checks passed. No provider request |
| Maven compile/package/JUnit | PASS | `mvn -f backend/pom.xml -s build/maven-settings.xml -B -ntp verify`; Java 21, PostgreSQL 17.12 local synthetic instance; 27 tests passed, zero failures/errors/skips |
| PostgreSQL migrations | PASS local V9-to-V11 upgrade | Flyway validated all 11 migrations and applied V10/V11 against local PostgreSQL 17.12. Fresh V1 and existing V7 Compose upgrades were not exercised. This is direct PostgreSQL, not Testcontainers |
| Testcontainers | BLOCKED | Docker/compatible container engine unavailable; `TEST_DB_URL` supplied the local PostgreSQL instance |
| Frontend lint/typecheck/build | PASS | `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd run build` in `frontend`; Next.js production build completed |
| Browser end-to-end | BLOCKED as a final clean run | A previous local Windows run emitted `✓ private workspaces survive API restart (45.1s)` and exercised two synthetic users, onboarding, company/contact, opportunity/application, outreach, export, activity, follow-up, reply, cross-user access and API restart. That runner was interrupted during teardown. The final rerun after adding health checks did not produce a final result and was stopped after persistent startup proxy failures. A run using bundled Chromium was blocked because its executable was absent. Not a container browser run |
| Local HTTPS/proxy check | PASS | `node scripts/check-ingress.mjs`; temporary loopback HTTPS, Secure/HttpOnly/SameSite cookie flags, spoofed X-Real-IP attempts and per-client throttling passed on the Boot 4 jar |
| OSV Java runtime scan | PASS, advisories not found | `MAVEN_REPOSITORY=build/m2 node scripts/audit-runtime.mjs`; 61 public Maven coordinates covering 64 packaged jars; query completed with zero reported findings |
| npm production audit | PASS | `npm.cmd audit --omit=dev --audit-level=high`; 0 vulnerabilities |
| Backup encryption unit test | PASS | `node --test scripts/backup-crypto.test.mjs`; one synthetic round-trip/tamper test passed |
| Backup helper syntax | PASS | `node --check scripts/backup.mjs` and `node --check scripts/restore.mjs` |
| Linux CI | BLOCKED | No configured GitHub remote/authorized CI run; `gh` unavailable. The workflow was inspected only |
| Docker image/Compose | BLOCKED | Docker executable/engine unavailable. No image builds or Compose lifecycle were attempted successfully |
| Container scan | BLOCKED | Requires image build/registry scanner |
| Backup creation/restore | BLOCKED | Scripts and procedure added; Docker-backed backup, isolated restore, role recovery, delete reconciliation and timed recovery drill not run |
| External providers | NOT RUN by policy | Zero requests, $0 provider expenditure |

The final JUnit run had 27 tests: 2 Greenhouse fixture decoder tests, 2 throttling tests, 3 deterministic template tests, 20 database-backed `WorkspaceTest`s. It included PostgreSQL-specific schema/role checks, invalid runtime credential rejection, PUBLIC SECURITY DEFINER privilege verification, readiness endpoint and V11 migration. Direct PostgreSQL tests do not prove Testcontainers or Compose role initialization.

## Security findings and limitations

V11 removes PUBLIC EXECUTE from trigger-only SECURITY DEFINER functions. All reviewed definer routines specify a safe fixed `search_path`; fixed schema/function calls are qualified. Runtime direct account deletion remains denied. The cryptographic suppression change replaces predictable account UUID salt with key-versioned HMAC. Old version-0 email/profile fingerprints remain during transition; name-only legacy fingerprints are not matched. Account IDs are not cryptographic secrets.

No verified Linux or Docker execution exists. Authentication throttling remains process-local and resets on restart; run one API instance per trusted ingress until distributed requirements are demonstrated. The database is isolated on a private Compose network, not public; DB TLS for single-host internal traffic is not configured. Backups contain contact and outreach data and require protected encrypted storage and separate key custody. Manual tombstone export leaves a resurrection window. Backup helper behavior with large multi-gigabyte databases, interruption recovery, permissions and role restore needs operational testing.

## Exact locally exercised commands

```powershell
# Backend: local synthetic PostgreSQL 17.12 through TEST_DB_URL, bypasses Testcontainers
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
$env:TEST_DB_URL='jdbc:postgresql://127.0.0.1:55439/postgres'
$env:DB_URL=$env:TEST_DB_URL
$env:DB_PASSWORD=(Get-Content build/pw -Raw).Trim()
$env:SUPPRESSION_HMAC_KEY=('a'*64)
$env:SUPPRESSION_KEY_VERSION='1'
$env:ACCOUNT_RETIRE_KEY=('b'*64)
$env:ACCOUNT_RETIRE_KEY_VERSION='1'
$env:SECURE_COOKIE='false'
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.3.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' -f backend/pom.xml -s build/maven-settings.xml -B -ntp verify

# Frontend from frontend/
npm.cmd run lint
npm.cmd run typecheck
npm.cmd run build
npm.cmd audit --omit=dev --audit-level=high

# Java packaged runtime OSV query
$env:MAVEN_REPOSITORY=(Join-Path (Get-Location) 'build/m2')
node scripts/audit-runtime.mjs
```

For the earlier browser workflow, use the configured `LOCAL_JAR`, synthetic `career_runtime` password and operator test invitation script. Existing port 3000 was occupied by another local listener, so that run used `E2E_PORT=3012`, `E2E_BASE_URL=http://127.0.0.1:3012`, `CHROME_CHANNEL=chrome`, and `npm.cmd --prefix frontend run e2e`. The test body passed, but its runner did not exit cleanly. A later final rerun after the readiness changes did not return a final result. The local JUnit PostgreSQL test path is not Testcontainers evidence.

## Release gates

| Gate | Status |
|---|---|
| Supported framework/dependency versions | PASS for official support and Maven resolution/compile; full Linux runtime remains unverified |
| Backend regression suite | PASS |
| Frontend production build | PASS |
| Linux CI | BLOCKED |
| Docker image builds | BLOCKED |
| Docker Compose lifecycle | BLOCKED |
| Testcontainers | BLOCKED |
| Cross-user authorization | PASS in JUnit; previous browser workflow assertions passed, final clean browser runner BLOCKED |
| Restricted database privileges | PASS in local PostgreSQL tests; deployment provisioning blocked |
| Migration upgrades | PASS local V9-to-V11; fresh V1 and existing V7-volume Docker upgrades BLOCKED |
| HTTPS ingress | BLOCKED for deployment (local loopback HTTPS/proxy check passed; this Nginx sample was not run on a target ingress) |
| Authentication throttling | PASS from Sprint 03 trusted-proxy tests; process-local limitation remains |
| Account deletion | PASS functional prior tests; backup reconciliation remains blocked |
| Contact suppression | PASS synthetic tests; key recovery/rotation runbook untested |
| Backup creation | BLOCKED |
| Isolated restoration | BLOCKED |
| Deletion reconciliation | BLOCKED |
| Dependency scanning | PASS Java OSV/npm production; container/action scan blocked |
| Container scanning | BLOCKED |
| Human review of private-beta policies | BLOCKED pending accountable review |

## Operator prerequisites to clear infrastructure blockers

Install Docker Desktop with Linux containers and Compose v2, start the engine, then from the repository root run `docker version`, `docker compose version`, `docker compose config -q`, and the README fresh/upgrade lifecycle. The existing README lists the Windows installer command; do not enable WSL/virtualization or install machine software without the host operator's authorization. Re-run Testcontainers with `TEST_DB_URL` unset so the suite must start its own PostgreSQL container.

No Git remote is configured and `gh` is not installed. To use hosted Linux CI, the repository owner should create/select the approved private GitHub repository, then locally run `git remote add origin <approved-repository-url>`, review `git remote -v`, and push `sprint-04-stabilization` only after explicitly authorizing the push. The workflow runs on push and pull request; this report does not claim a hosted run.

## Recommendation

Remain **NO-GO for private beta deployment** until Linux CI, Docker and Testcontainers, fresh and existing-volume Compose lifecycle, restricted role ownership, ingress, full encrypted backup/restore/reconciliation, and human review pass. Sprint 05 should be a small release-candidate operations sprint focused on automating deletion-ledger durability/export, finishing those gates, reviewing policy drafts and fixing any scanner findings. Do not expand external provider or messaging capabilities before the release gates close.
