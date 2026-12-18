# Sprint 04.1 — Release verification closure

**Date:** 2026-12-18
**Local evaluation:** CONDITIONAL GO
**Containerized release candidate:** BLOCKED
**Hosted private beta deployment:** NO-GO

No application deployment, Monid request, external enrichment or provider spend occurred. Provider expenditure: **$0**.

## Summary

The final local two-user Playwright run now terminates cleanly with exit code 0. Backend verification passed against an isolated local PostgreSQL 17.12 instance, frontend checks passed, and the database process restart preserved synthetic workspace state. This is Windows/local PostgreSQL evidence. Docker Engine and `gh` are unavailable on this workstation. The approved private GitHub remote is now configured and is reachable; pushing this branch is the next step that will trigger hosted Linux CI.

Deletion durability remains a material blocker: the current encrypted tombstone export is operator-triggered, so deletion and export are not atomic across independent durable systems. No operator-approved external append-only storage or custody mechanism is provisioned. Do not use real beta data until that gap is closed and tested.

## Source control and privacy review

- Branch: `sprint-04-stabilization`. Origin points to the operator-approved private repository.
- Reviewed the tracked source tree and all Git object blobs (132 unique blobs). No credential/token/private-key patterns or database dump artifacts were found. The only nonstandard email literal in source is a synthetic `example.invalid` fixture. Local `.env`, build output, PostgreSQL files and generated test invitations are ignored and excluded.
- Git commit metadata contains a personal author email. It is metadata rather than application content; the repository is private and the operator explicitly authorized pushing this history. Consider configuring a GitHub noreply address for future commits. This report does not reproduce the address.
- Corrected `.gitignore` exceptions so the required V8 migration and Nginx sample are visible to Git; they had been hidden by broad ignore patterns.
- No commit or push is implied by local test evidence. Review staged contents and `git diff --cached --check` before committing.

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
| Fresh database migration | PASS (local PostgreSQL) | Same Maven `verify` command against a newly initialized synthetic database | Flyway applied V1–V11. Compose fresh-volume path remains unverified. |
| Existing V7 upgrade | BLOCKED locally; hosted CI pending | `V7MigrationUpgradeTest` runs under Maven verify when Docker is available and `TEST_DB_URL` is unset | New Testcontainers test skips locally because Docker is absent/direct DB is configured. A synthetic V7-to-current Docker upgrade has not yet run. |
| Frontend lint | PASS | `npm.cmd run lint` from `frontend` | Exit 0 after E2E process changes. |
| Frontend type check | PASS | `npm.cmd run typecheck` from `frontend` | Exit 0 after E2E process changes. |
| Frontend production build | PASS | `npm.cmd run build` from `frontend` | Production build passed before the final changes, which were confined to Playwright startup/teardown. Hosted CI will rebuild the committed tree. |
| Browser two-user workflow | PASS (local Windows) | `npm.cmd run e2e` from `frontend` with `E2E_API_PORT=8081`, `E2E_PORT=3025`, `E2E_BASE_URL=http://127.0.0.1:3025`, local jar and synthetic invitation helper | 1 test passed; runner exited 0 after 50.5 seconds. Covered separate users, onboarding, company/contact/opportunity/application/outreach, cross-user denial and API restart. API and frontend ports closed afterward; unrelated occupied port 8080 was not touched. Not containerized. |
| Database restart persistence | PASS (local PostgreSQL) | Stop/start only the isolated `build/sprint04-1-pg` cluster; compare synthetic table counts and migration version | Schema remained V11; all compared account/workspace/application/outreach/suppression/deletion-ledger counts matched. No Docker volume evidence. |
| Testcontainers | BLOCKED locally; hosted CI pending | `mvn -f backend/pom.xml -s build/maven-settings.xml -B -ntp verify` with `TEST_DB_URL` unset | Docker unavailable. The local run used a direct PostgreSQL URL and skipped the container-only migration-upgrade test. |
| Docker builds and Compose | BLOCKED locally; hosted CI pending | `docker version`, `docker compose version`, then workflow Compose lifecycle | Docker executable/engine unavailable; no local container build/start was claimed. |
| Linux CI | BLOCKED pending push/run | `.github/workflows/verify.yml` runs on Ubuntu on push/PR | Workflow has not yet run for this branch. Push is authorized and will trigger it. |
| Runtime dependency audit (Java) | PASS | `node scripts/audit-runtime.mjs` with Java 21 and `MAVEN_REPOSITORY=build/m2` | OSV query completed for 61 Maven coordinates / 64 packaged JARs with no findings. |
| JavaScript dependency audit | PASS | `npm.cmd audit --audit-level=high` from `frontend` | Zero vulnerabilities reported. |
| Backup crypto helper | PASS | `node --test scripts/backup-crypto.test.mjs` | One synthetic round-trip/tamper test passed. This does not prove a PostgreSQL backup/restore. |
| Backup creation | BLOCKED | `node scripts/backup.mjs` requires Compose and a protected external backup directory/key | No database backup was created in this environment. |
| Isolated restoration and damaged/wrong-key/interrupted cases | BLOCKED | `node scripts/restore.mjs ...` requires Docker Compose and isolated target | No restore drill or elapsed recovery measurement. RPO 24h/RTO 4h remain proposed, not measured. |
| Deletion reconciliation | BLOCKED | `migrate export-deletions` / `reconcile-deletions` require current database and separately durable external ledger | Current manual export leaves a deletion-to-export gap. No independent store is provisioned; production remains NO-GO. |
| Migration/runtime credential separation | PASS in source and local restricted-role tests; Compose BLOCKED | Backend verify + source inspection of Compose, entrypoint and `scripts/upgrade-roles.sql` | Runtime rejects migration variables and runtime-role checks are covered locally. Actual fresh/upgrade Compose ownership/privilege layout remains unverified. |
| HTTPS ingress / trusted proxy | PASS locally, production BLOCKED | `node scripts/check-ingress.mjs` | Temporary loopback HTTPS and spoofed forwarding-header checks passed in prior Sprint 04 run. Production Nginx/TLS termination has not been exercised. |
| Container and CI action scans | BLOCKED | No Docker image or scanner invocation possible; workflow does not presently establish a container scan | Add a pinned scanner in CI or run an approved scanner after image build; review findings rather than suppressing. |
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

Commits `c8fe468`, `ce468ef`, `0ff1658`, `0a2e71d`, `c782717`, `b2ee9c9` and `3411dbd` were pushed to `sprint-04-stabilization`; GitHub confirmed each branch head. Run 1 failed because the fresh Testcontainers database lacked `career_runtime` before Flyway V8; the fixture now provisions the synthetic restricted role before Spring starts. Run 2 passed backend/Testcontainers, Java scanning, backup crypto tests, npm audit, lint, type checking and production build, then failed because Playwright 1.59.1 does not support the Ubuntu 26.04 image selected by `ubuntu-latest`; CI is pinned to Ubuntu 24.04. Run 3 hit an HTTP 429 fetching Gson for Sprint 00; bounded retries now retain the pinned SHA-256 verification. Run 4 passed Sprint 00, backend/Testcontainers and security checks, then hit the 30-minute workflow timeout within the combined frontend step. Run 5 was canceled after its 30-minute timeout during the managed Chromium download. Run 6 passed all backend, scan, frontend and build steps; Docker built all application images, initialized a fresh PostgreSQL volume, applied migrations and reached API health, then the runner subnet conflicted with `172.28.0.0/24`. Run 7 passed the same build and test stages, created its configured `172.29.250.0/24` network, initialized the database, migrated and reached API health; web startup then failed because fixed address `.3` was already in use. The web/proxy fixed address is now `.10`, above the low addresses allocated to database/migration/API containers. The next run must verify E2E and container persistence. The workflow uses the Chrome browser included in the pinned Ubuntu 24.04 image ([runner image inventory](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md)); Playwright supports branded browsers ([browser options](https://playwright.dev/docs/browsers)). No deployment is authorized.
