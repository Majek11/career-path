# Sprint 02 · Discovery and application tracking · 2026-12-17

**CONDITIONAL GO for local evaluation. Production remains unapproved.** Two synthetic users exercised the real application. No live job discovery, Monid, enrichment, submissions or messaging. Provider spend $0. Public documentation and dependency registry checks were separate from provider execution.

## Workflow and data

From Companies, open an owned company and choose Add opportunity. Leave unavailable fields blank. Discover searches title, company, location and technology and filters by stage, availability and archive state. Open an opportunity to see preference evidence, source, dates and details. Save to pipeline starts SAVED. Change stage, link contacts and record follow-up details. Applications shows tracked postings including archived ones, ordered by earliest follow-up. The dashboard shows unarchived opportunity and total application counts plus up to five earliest dated actions, including overdue items. No action sends anything.

[ADR 003](../adr/ADR_003_OPPORTUNITIES.md) explains the separation of posting evidence, tracking and history. V3 adds revocation, row versions, boards, opportunities, applications, same-company contact links and transition triggers. V4 supplies three-valued matching functions. V5 restricts public schema creation and grants runtime privileges when career_runtime exists. V1 and V2 remain unchanged. Applied V3–V5 to the existing local V2 test cluster. An initial SQL error rolled back before the corrected V3 was applied.

## Contracts

Same-origin /api, session and X-CSRF-TOKEN rules from [Sprint 01](SPRINT_01.md) continue. Principal names internally use immutable account IDs. GET /me still returns email. Send X-Version with the version read from the target object, excluding version and IDs from replacement bodies. Profiles and preferences start at 0. Existing company/contact edits and contact deletion require the current version. Stale versions return 412. Reload before reapplying. New browser code is required for these writes. Unauthorized reads return 401, inaccessible records 404, invalid input 400, uniqueness conflicts 409, excessive size 413 and cooldown 429.

| Method and path | Input and result |
|---|---|
| GET /companies | page, size, q, status. Counts via /companies/counts |
| GET /jobs | page, size, q, stage, availability, archived, pipeline. Summary rows with derived match and follow-up. Pipeline includes archived records |
| GET /jobs/summary | jobs and tracked counts |
| POST /jobs?company={uuid} | validated JobOpportunity JSON. Returns UUID. Source assigned MANUAL |
| GET /jobs/{id} | company, source, posting snapshot, current top-level availability, first_seen, last_seen, synced, match, optional application, contact IDs and newest-first history |
| PUT /jobs/{id} | full manual posting replacement with posting version |
| PUT /jobs/{id}/archive?archived=true or false | posting version. No stage changes |
| PUT /jobs/{id}/application | application version, 0 on first save. stage, applied, method, notes, action, followUp, contacts UUID array. Dates YYYY-MM-DD |
| GET, PUT /companies/{id}/board | empty object or current board. Create once with source GREENHOUSE and token of 1–80 ASCII letters, digits, underscores or hyphens |
| POST /companies/{id}/board/refresh | manual check. Read state even on HTTP 200. DISABLED is never a successful provider fetch |

Both collections use zero-based pages, default 20, maximum 50, page bound 100000. Offset pagination may shift under concurrent inserts. A full final page can lead to one empty next page. Posting fields are title, externalId, originalUrl, applicationUrl, location, workplace, employment, seniority, description, technologies, minimum, maximum, currency, published and availability. Only title and availability required. OPEN, CLOSED and UNKNOWN are independent of archive. HTTPS links are stored without fetching. Manual last_seen reflects entry/edit. No supplied publication date or compensation is inferred. Application stages after initial SAVED allow PREPARING, APPLIED, SCREENING, INTERVIEWING, OFFER, REJECTED, WITHDRAWN and corrections to any stage. Only changed stages produce history.

## Provider matrix and limits

| Provider | Official listing contract | Verification |
|---|---|---|
| [Greenhouse](https://docs.greenhouse.io/job-board.html) | GET https://boards-api.greenhouse.io/v1/boards/{board_token}/jobs. jobs array, id, title, absolute_url, optional location.name and meta.total. Public listing access | Request construction, decoding and sync exercised with invented fixtures only |
| [Lever](https://github.com/lever/postings-api) | GET /v0/postings/{site}?mode=json on regional API hosts. List with id, text, categories, hostedUrl, applyUrl. skip/limit | Documentation only |
| [Ashby](https://developers.ashbyhq.com/docs/public-job-posting-api) | GET /posting-api/job-board/{name} on api.ashbyhq.com. jobs, publishedAt, jobUrl, applyUrl and optional compensation | Documentation only |
| Monid | Previous cost and rights gates remain | No adapter invocation |

No authorization for commercial reuse, free quota guarantee or service reliability established. Only Greenhouse is configurable. The adapter builds a fixed HTTPS GET with an eight-second request timeout. No network sender, DNS resolution, redirects or live enable flag exists. DNS pinning, connect timeout and actual read deadline enforcement remain blocked until a transport is authorized. The UI reports disabled state. Fixtures are confined to tests. Use only isolated test databases.

The parser limits bytes to 1 MiB, nesting to 32, string length to 65536 and snapshots to 500 unique IDs. It rejects duplicate JSON keys, trailing data, unsafe destinations and markup in selected text. HTML content is discarded and React renders text. Require a nonempty count-complete snapshot with valid entries. Only then close missing Greenhouse postings for that board. No closure after an empty, malformed, incomplete or failed result. A provider returning a self-consistent partial list remains a risk before live approval. Duplicate IDs reject a snapshot. Repeated snapshots update observation metadata without duplicating records. Per-board conditional update provides a persistent five-minute cooldown and concurrent exclusion. Provider codes include DISABLED, RATE_LIMITED, REDIRECT, TIMEOUT, OVERSIZE, MALFORMED, INCOMPLETE and UNAVAILABLE. No background poller. A mistaken board identifier currently needs operator correction.

## Alignment v1

Compute at read time so edits take effect immediately. Rank by confirmed points descending then first seen and ID. Title 30 and technology 20 emphasize stated work and skills. Industry, employment type, location, workplace and annual compensation each contribute 10. Each criterion is an exact case-insensitive trimmed comma-list intersection. Technology combines profile skills and preferred technologies. Industry comes from the saved company. ANY workplace, missing evidence or missing preference means unknown. Remote never implies location eligibility. For same-currency annual amounts, minimum at or above the target confirms alignment, maximum below it indicates mismatch, otherwise unknown. No FX or salary estimates.

Only confirmed criteria earn weight. Display each outcome and assessed weight (matches plus mismatches) alongside points out of 100. Zero assessed means no evidence. This conservative ranking favors complete records and does not understand synonyms or geography. No demographic fields or hiring prediction.

## Hardening and operations

- Spring Security still rotates sessions, checks CSRF and invalidates on logout. Active ownership is checked per request. Account recreation cannot reuse the old email session. Secure cookie flags verified separately from HTTP-only development. No TLS termination test.
- Authentication allows 20 attempts per observed address per minute per process. Ignore forwarded headers by default. TRUSTED_PROXY accepts one exact immediate peer and only a single validated X-Real-IP. Enable only if that peer strips and replaces incoming headers. The bundled Next proxy is not trusted by default and clients can share its bucket. Counters reset on restart.
- Reject oversized requests above 256 KiB and transfer-encoded requests. Restrict profile URLs, company host parsing and LinkedIn contact paths. No credentials in client storage. Error handling avoids returning raw diagnostics. Compose reduces PostgreSQL error detail. No full infrastructure log audit.
- Run `(Read-Host 'Invite email') | node scripts/invite.mjs --revoke` to invalidate unused invitations for that address. Redemption uses the same row lock and expiry predicate. Already accepted accounts need separate deactivation.
- Compose provisions career_runtime for ordinary queries. Flyway uses the separate owner credential in the same API process. Runtime cannot directly edit or delete transitions. No RLS. Before upgrading an existing volume, back it up, add a separate random RUNTIME_PASSWORD in .env, recreate only db with the updated Compose config, and run `docker compose exec -T db psql -U career -d career -f /docker-entrypoint-initdb.d/01-runtime.sql` once if the role is missing, before V5. New volumes initialize automatically. If V5 already ran without the role, apply its grants with the owner after provisioning. Keep the migration password out of the serving process before production.
- Proposed private-beta policy pending review. Minimize notes, retain archived jobs until deletion, purge expired/revoked/used invitations after 30 days and honor verified erasure requests by disabling the account, removing its invitations and deleting its account row in a transaction. Owned records cascade. Retain an external deletion ledger for replay on recovery. No automatic purge service. Daily encrypted backups outside the repository, 30-day rotation, restricted access and monthly isolated restore drills are deployment requirements. Test recovery used a stopped same-version cluster without external tablespaces. No production backup or deletion was performed.

## Verification ledger

| Check | Result |
|---|---|
| Sprint 00 | 126 checks passed using unchanged compiled synthetic probe |
| Maven Wrapper verify | exit 0, 14 JUnit tests, zero skips/errors/failures. Two limiter tests, two fixture adapter tests, ten Spring MockMvc integration tests against PostgreSQL 17.12 |
| Node 26.13.1 | ESLint 10.17.0, typecheck and Next production webpack build passed. npm audit reported zero vulnerabilities |
| Chrome Playwright | One expanded two-user scenario passed in 25.2 seconds including startup. Real Next production server, packaged API, restricted runtime login and PostgreSQL. Disabled board association, manual job, 30-point explanation, SAVED → APPLIED → INTERVIEWING, contact and follow-up, isolation, sign-in and history after API restart |
| Cookie probe | Secure, HttpOnly and SameSite=Lax observed on a loopback HTTP response with Secure enabled. No credential printed |
| Recovery | Copied stopped database to a second data directory. Restored on port 55440. Verified contact link and three transitions, exercised cascading account deletion and rolled back. Both servers stopped afterward |
| Docker, Testcontainers, Linux CI | Unexecuted. No Docker command, WSL only returned installation help and no Git remote configured. No container image scan, Compose issuer or volume test |
| Provider activity | Zero live listing requests, no paid services, no submissions, zero cost |

Integration tests cover revocation, oversized requests, stale updates, deleted/recreated accounts, unauthorized and cross-user access, contact ownership rollback, unknown score evidence, pagination bounds, concurrent refresh, repeated, invalid and incomplete snapshots, independent stage corrections, append-only history and closure without application loss. MockMvc substitutes HTTP. The provider transport is simulated. Playwright does not run live discovery. Readiness probes can encounter connection refusals while the API restarts. An initial stage locator timed out after a successful save. Using the accessible combobox role resolved it.

The first OSV pass flagged seven packages. Updated PostgreSQL JDBC 42.7.15, Jackson BOM 2.23.1, Log4j 2.26.1 and Tomcat 10.1.63. Final OSV batch covered 46 packaged coordinates. Three Spring 6.2.19 findings remain: [EscapedErrors](https://github.com/advisories/GHSA-549f-4rpc-3rw9), [SSE fragment rendering](https://github.com/advisories/GHSA-j9f9-w8pj-32f8) and [XsltView](https://github.com/advisories/GHSA-pc63-qcmh-9cmg). No corresponding view or streaming logic identified here. This is not a vulnerability clearance. No newer public 6.2 patch found in Maven Central. The audit script returns nonzero on findings. It maps local jar names to Maven cache coordinates and sends public package/version pairs to OSV. Build plugins and test dependencies are outside its scope.

### Local commands

PowerShell from repository root. Use the [Sprint 01 portable setup](SPRINT_01.md) through database startup, with the same synthetic test prerequisites, and the README probe compile instructions. Do not reinitialize an existing cluster. Existing stopped test cluster startup and verification follow. On a fresh installation run test-role once before V5. In this run the same role bootstrap was executed from the ignored build/tools directory with its local pg module. All password files stay under ignored build/.

```powershell
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
$pg="$PWD\build\pg17-tools\node_modules\@embedded-postgres\windows-x64\native\bin"
# Only for an existing stopped cluster
& "$pg\pg_ctl.exe" -D build/pg17 -l build/postgres17.log -o "-p 55439 -h 127.0.0.1" start
if (!(Test-Path build/runtime-pw)) { node scripts/test-role.cjs }
& "$env:JAVA_HOME\bin\java.exe" -cp "build/classes;build/gson.jar" ProbeTest
$env:DB_PASSWORD=Get-Content build/pw
$env:DB_URL='jdbc:postgresql://127.0.0.1:55439/postgres'
$env:TEST_DB_URL=$env:DB_URL
$env:SECURE_COOKIE='false'
Push-Location backend
.\mvnw.cmd -B -ntp verify
Pop-Location
node scripts/audit-runtime.mjs
$env:MIGRATION_USER='career'
$env:MIGRATION_PASSWORD=$env:DB_PASSWORD
$env:DB_USER='career_runtime'
$env:DB_PASSWORD=Get-Content build/runtime-pw
node scripts/check-session.mjs
$env:LOCAL_JAR="$PWD\backend\target\workspace-1.0.jar"
$env:LOCAL_INVITER="$PWD\scripts\test-invite.cjs"
$env:CHROME_CHANNEL='chrome'
$env:NEXT_TELEMETRY_DISABLED='1'
Push-Location frontend
# Clean checkout only. Development used npm install -D --save-exact eslint@10.17.0 --ignore-scripts --no-fund
npm.cmd ci --ignore-scripts
npm.cmd run lint
npm.cmd run typecheck
npm.cmd run build
npm.cmd audit --audit-level=high
npm.cmd run e2e
Pop-Location
# Recovery drill. Use a new destination each time.
& "$pg\pg_ctl.exe" -D build/pg17 stop
if ($LASTEXITCODE -or (Test-Path build/restore02)) {throw 'Require clean shutdown and fresh destination'}
Copy-Item build/pg17 build/restore02 -Recurse -ErrorAction Stop
& "$pg\pg_ctl.exe" -D build/restore02 -l build/recovery.log -o "-p 55440 -h 127.0.0.1" start
if ($LASTEXITCODE) {throw 'Restore startup failed'}
$env:DB_PASSWORD=Get-Content build/pw
try { node scripts/recovery-check.cjs } finally { & "$pg\pg_ctl.exe" -D build/restore02 stop }
```

## Sprint 03

Resolve Spring support and advisories, run clean Linux CI with Docker, validate restricted-role installation and upgrades, test real ingress throttling and TLS, and operationalize backups, retention and deletion. Review Greenhouse licensing, cost, egress and quota controls before considering any live test. No production release or outreach authorized.
