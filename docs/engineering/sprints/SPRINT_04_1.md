# Sprint 04.1 — Release verification closure

**Date:** 2026-12-18
**Local evaluation:** CONDITIONAL GO
**Containerized release candidate:** CONDITIONAL GO pending image and workflow security scans
**Hosted private beta deployment:** NO-GO

No application deployment, Monid request, external enrichment or provider spend occurred. Provider expenditure: **$0**.

## Summary

The final local two-user Playwright run terminates cleanly with exit code 0. Hosted Ubuntu CI now passes backend/Testcontainers, frontend, image builds, Compose startup, migration and the two-user browser workflow. Run 9 additionally verified schema/table-count persistence after restarting PostgreSQL, then restarted API/web and shut Compose down cleanly. Local PostgreSQL and Windows results are reported separately from hosted container evidence. Docker and `gh` remain unavailable on this workstation.

Deletion durability remains a material blocker: the current encrypted tombstone export is operator-triggered, so deletion and export are not atomic across independent durable systems. No operator-approved external append-only storage or custody mechanism is provisioned. Do not use real beta data until that gap is closed and tested.

## Source control and privacy review

- Branch: `sprint-04-stabilization`. Origin points to `Majek11/career-path`; GitHub reports the repository as public, which the operator confirmed is intentional.
- Reviewed the tracked source tree and all Git object blobs (132 unique blobs). No credential/token/private-key patterns or database dump artifacts were found. The only nonstandard email literal in source is a synthetic `example.invalid` fixture. Local `.env`, build output, PostgreSQL files and generated test invitations are ignored and excluded.
- Git commit metadata contains a personal author email. It is metadata rather than application content, but is visible in the public repository. Consider configuring a GitHub noreply address for future commits. This report does not reproduce the address.
- Corrected `.gitignore` exceptions so the required V8 migration and Nginx sample are visible to Git; they had been hidden by broad ignore patterns.
- Reviewed the staged source and `git diff --cached --check` before the authorized commits and pushes. The history scan found no credentials, database dumps or actual personal profile/contact data.

## Changes in this verification pass

- Browser test process ownership is explicit: Playwright starts and awaits its API process, probes API and proxy readiness, starts Next as an owned child, and cleans up only those exact child processes. Port selection is configurable. The previously busy default API port was left untouched.
- Added a Docker-gated Testcontainers regression that creates a synthetic V7 database, applies current migrations, and checks preserved records, ownership and restricted-role privileges. It is skipped when `TEST_DB_URL` is set or Docker is unavailable; local execution did skip it.
- Documented local reproduction and missing DB environment setup in README. Updated application startup to fail with a named missing-setting error rather than passing a null JDBC URL.
- Exposed the V8 keyring migration and the private Nginx ingress sample to source control through explicit ignore exceptions.

## Exact verification evidence

Commands below were executed from the repository root unless stated otherwise. Local database credentials came from ignored `.env`; no credential values are included here.

| Area | Status | Command/evidence | Result and remaining remediation |
|---|---|---|---|
| Source audit | PASS | `git cat-file --batch-all-objects` blob inventory plus secret-pattern and sensitive-extension scan; `git status --short --branch` | 132 unique blobs reviewed; no secret patterns or DB artifacts. Synthetic fixture email and personal author metadata noted above. Repeat staged scan before commit. |
| Backend compile and JUnit | PASS (local PostgreSQL) | `mvn -f backend/pom.xml -s build/maven-settings.xml -B -ntp verify` with Java 21 and `TEST_DB_URL` set to isolated local PostgreSQL | 28 tests: 27 passed, 0 failures/errors, 1 Docker-gated test skipped. All 11 migrations applied in the test database. Not Testcontainers evidence. |
| Fresh database migration | PASS (local and hosted Compose) | Maven `verify`; GitHub Actions run 9 Docker Compose startup | Flyway applied V1–V11 in the local fresh DB and hosted fresh Compose volume. |
| Existing V7 schema upgrade | PASS (hosted Testcontainers) | `V7MigrationUpgradeTest` as part of `sh mvnw -B -ntp verify` in run 9 | One synthetic V7 account survived upgrade through V11; role ownership and privilege assertions passed. |
| Existing-volume role conversion | PENDING hosted run 10 | Updated `V7MigrationUpgradeTest` runs `scripts/upgrade-roles.sql` against a synthetic V7 database owned by legacy role `career` before upgrading with `career_migrator` | The run 9 test did not execute this script. Run 10 must pass this new path; no production volume is involved. |
| Frontend lint | PASS | `npm.cmd run lint` from `frontend` | Exit 0 after E2E process changes. |
| Frontend type check | PASS | `npm.cmd run typecheck` from `frontend` | Exit 0 after E2E process changes. |
| Frontend production build | PASS (local and hosted) | `npm.cmd run build`; GitHub Actions run 9 | Hosted production build passed on the final pre-scan tree. |
| Browser two-user workflow | PASS (local Windows) | `npm.cmd run e2e` from `frontend` with `E2E_API_PORT=8081`, `E2E_PORT=3025`, `E2E_BASE_URL=http://127.0.0.1:3025`, local jar and synthetic invitation helper | 1 test passed; runner exited 0 after 50.5 seconds. Covered separate users, onboarding, company/contact/opportunity/application/outreach, cross-user denial and API restart. API and frontend ports closed afterward; unrelated occupied port 8080 was not touched. Not containerized. |
| Database restart persistence | PASS (local PostgreSQL and hosted volume) | Local isolated PostgreSQL stop/start comparison; GitHub Actions run 9 `Database restart and volume persistence` step | Hosted step compared V11 and row counts for account/profile/employment/preferences/company/contact/opportunity/application/history/outreach/suppression/deletion tables before/after DB restart, then verified API/web health. Only synthetic CI data was used. |
| Testcontainers | PASS (hosted); BLOCKED locally | GitHub Actions run 9 `sh mvnw -B -ntp verify` | 28 tests, zero failures/errors/skips. The hosted `V7MigrationUpgradeTest` ran against PostgreSQL 17.12 Testcontainers. Local Docker is absent. |
| Docker builds and Compose | PASS (hosted); BLOCKED locally | GitHub Actions run 9 `docker compose build`, `up -d`, `restart`, `down` | API/migration and frontend images built; fresh volume migrated, runtime API and web became healthy; browser E2E passed; database and API/web restarts preserved synthetic state; shutdown succeeded. Existing V7 Compose role-conversion path remains unverified. |
| Linux CI | PASS (hosted) | `.github/workflows/verify.yml`, run 9 on `ubuntu-24.04` | All configured steps passed on commit `8a66581`, including backend, audits, frontend build, browser and database restart. Run 10 adds image/workflow security scans. |
| Runtime dependency audit (Java) | PASS | `node scripts/audit-runtime.mjs` with Java 21 and `MAVEN_REPOSITORY=build/m2` | OSV query completed for 61 Maven coordinates / 64 packaged JARs with no findings. |
| JavaScript dependency audit | PASS | Local full `npm.cmd audit --audit-level=high`; hosted run 9 scanned production packages; run 10 changes hosted check to full dependency graph | Prior full local scan reported zero vulnerabilities; hosted full graph result pending. |
| Backup crypto helper | PASS | `node --test scripts/backup-crypto.test.mjs` | One synthetic round-trip/tamper test passed. This does not prove a PostgreSQL backup/restore. |
| Backup creation | BLOCKED | `node scripts/backup.mjs` requires Compose and a protected external backup directory/key | No database backup was created in this environment. |
| Isolated restoration and damaged/wrong-key/interrupted cases | BLOCKED | `node scripts/restore.mjs ...` requires Docker Compose and isolated target | No restore drill or elapsed recovery measurement. RPO 24h/RTO 4h remain proposed, not measured. |
| Deletion reconciliation | BLOCKED | `migrate export-deletions` / `reconcile-deletions` require current database and separately durable external ledger | Current manual export leaves a deletion-to-export gap. No independent store is provisioned; production remains NO-GO. |
| Migration/runtime credential separation | PASS fresh Compose + V7 Testcontainers; legacy volume path BLOCKED | Run 9 Compose migration/runtime startup and V7 Testcontainers role checks | API became healthy with runtime credentials only; migration job completed separately. The upgrade script for preexisting Sprint 03 volumes is not yet executed. |
| Authentication throttling | PASS (prior local verification); production topology BLOCKED | `node scripts/check-ingress.mjs`; `ThrottleTest` | Trusted-proxy spoof resistance and per-IP throttling were previously verified locally. Counters remain process-local; only one API instance behind the reviewed ingress is supported. |
| Account deletion | PASS functional path; durable recovery BLOCKED | Backend account deletion/ownership tests and `V10__account_deletion_ledger.sql` source review | Session invalidation and cascading deletion are covered. A deletion after an old backup can still resurrect without an independently durable tombstone ledger; production remains NO-GO. |
| Contact suppression | PASS functional path; key recovery unverified | Backend suppression tests and V8/V10 migration tests | Email/profile identifiers remain account-scoped; legacy version-0 fingerprints remain matchable. Key rotation/recovery and backup expiry interaction still require an operational drill. |
| HTTPS ingress / trusted proxy | PASS locally, production BLOCKED | `node scripts/check-ingress.mjs` | Temporary loopback HTTPS and spoofed forwarding-header checks passed in prior Sprint 04 run. Production Nginx/TLS termination has not been exercised. |
| Container and CI action scans | PENDING hosted run 10 | New pinned Anchore/Grype image scans and zizmor workflow analysis in `.github/workflows/verify.yml` | Run 9 did not include these checks. Run 10 will scan the built API/migration and web images at high/critical severity and statically audit workflow/action references. Resolve reported issues; do not suppress findings to pass. |
| Policy review | BLOCKED | Human/legal review checklist in `docs/operations/PRIVATE_BETA_CHECKLIST.md` | Accountable owner and qualified reviewer must approve retention/privacy/incident policies. |

### Local backend command

The successful command used the following shape; environment values are intentionally omitted:

```powershell
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
$env:TEST_DB_URL='<isolated local PostgreSQL JDBC URL>'
$env:DB_PASSWORD='<read from ignored local .env>'
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.3.0.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' -f backend/pom.xml -s build/maven-settings.xml -B -ntp verify
```

The successful E2E command was `npm.cmd run e2e` from `frontend` with `LOCAL_JAR`, `LOCAL_INVITER`, database/test ports and synthetic runtime secrets set in the process environment. The local inviter accepts only synthetic `example.com` addresses and writes invitation digests to the isolated test database.

## Deletion durability design required before production

The database ledger is append-only within a database, but a restore from a backup made before a deletion cannot contain the later tombstone. Export-after-delete is therefore not durable enough. The next implementation must use an independently durable append-only destination with idempotent event identity, and must fail closed until its write is acknowledged before deletion is considered complete. Restore orchestration must reconcile the complete authenticated ledger before readiness/traffic; replay must be idempotent, retries must resume after interruption, and reconciliation failure must keep the service unavailable. The storage, encryption/key custody, retention and operator ownership need an explicit decision. None is silently assumed or provisioned here.

## Hosted CI and remaining action

Hosted run 8 (commit `baa9f42`) passed all 28 JUnit tests including the Testcontainers V7-to-V11 upgrade, Java OSV scan, backup crypto test, npm production audit, frontend lint/typecheck/build, Docker image builds, fresh Compose startup/migration/runtime health, the two-user Playwright workflow (1 passed), API restart persistence and clean Compose shutdown.

Hosted run 9 (commit `8a66581`) passed the same checks and added a PostgreSQL container restart. A synthetic snapshot compared schema version and row counts for accounts, profiles, employment, preferences, companies, contacts, opportunities, applications, application contacts, transitions, conversations, outreach history, suppression and deletion ledger before/after restart. All counts matched; API and web health probes passed; Compose shutdown succeeded. Database output included no record values.

Run 10 adds pinned full-SHA GitHub Actions dependencies, zizmor workflow analysis, full npm dependency audit and Grype scans of API/migration and web images. These scan results are pending. Production/private beta remains NO-GO because container and action scans need to pass, the old-volume role-upgrade script remains unexercised, HTTPS ingress and backup/restore drills remain unverified, deletion tombstones are not independently durable, and draft policies need human/legal review. No deployment is authorized.
