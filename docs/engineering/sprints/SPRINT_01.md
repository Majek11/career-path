# Sprint 01 · Private workspace · 2026-12-17

**CONDITIONAL GO** for local evaluation and Sprint 02 hardening. The two-user workflow passed on Windows. Gate deployment on Docker, CI, privacy and security checks below. No live provider activity or expenditure.

## Delivered

Java 21 and Spring Boot 3.5.16 modular monolith with Spring Security, validation, JdbcTemplate/JdbcClient and Flyway. The five capability packages are identity, profile, discovery (preferences only), companies and contacts. No provider calls or messaging. [Authentication and privacy ADR](../adr/ADR_002_PRIVATE_BETA.md).

Next.js 16.5.3 App Router, React 19.3.1 and TypeScript 5.9.3. Routes include /accept, /login, /onboarding, /profile, /preferences, /companies, /companies/new, /companies/{id}, /settings and /. Dashboard counts include archived companies and their contacts. Account settings show identity, link to profile and allow sign-out. Lists search and filter in the browser. No pagination in this beta. Required inputs, labels, keyboard focus styles, responsive layout, pending, empty and failure states are included.

V1 creates accounts, invitations, profiles, employment, preferences, companies and contacts. JSONB holds bounded profile and preference forms. Employment uses ordered child rows replaced transactionally. V2 tightens profile and preference checks and the optional email shape. Foreign keys, update triggers and indexes protect integrity. Company uniqueness spans all statuses per owner and normalized domain. Parse HTTP(S) with no network lookup, reject userinfo and unsupported hosts, lowercase and strip leading www and a trailing dot. Distinct subdomains remain distinct. Archive retains research. Restore selects DISCOVERED. Concurrent edits use last writer wins.

## HTTP contract

All routes below start with /api. Send same-origin cookies and X-CSRF-TOKEN from GET /csrf (token string) on every write. JSON unless specified. Full replacements omit read-only identifiers. See [form definitions](../../../frontend/app/forms.tsx) and backend request records for exact names.

| Method and route | Contract |
|---|---|
| POST /accept | email, password (12–128 characters), token (64 lowercase hex digits). 200 on success. Login follows separately |
| POST /login, /logout | form username and password for login, empty logout. 204 |
| GET /me | authenticated email |
| GET, PUT /profile | firstName, lastName, years 0–80, headline, summary, country, location, portfolio, github, linkedin, skills, experience array. Roles require company, position, started, ongoing, ended for completed roles and optional description. Dates YYYY-MM-DD |
| GET, PUT /preferences | titles, industries, locations, mode ANY/REMOTE/HYBRID/ONSITE, types, relocate, technologies, optional positive annual salary and ISO currency together |
| GET, POST /companies | summary array with counts or create returning UUID. name, website and status required, industry, location, reason and notes optional |
| GET, PUT /companies/{id} | detail or replacement. Status DISCOVERED, RESEARCHING, INTERESTED, NOT_INTERESTED or ARCHIVED |
| GET, POST /companies/{id}/contacts | list or create returning UUID. name, source, verification UNVERIFIED/INVALID, preference UNKNOWN/EMAIL/LINKEDIN, blocked boolean, optional title, linkedin, email and notes |
| PUT, DELETE /companies/{id}/contacts/{contactId} | replace or permanently remove owned record |

Reads and ordinary writes return 200. Empty professional data returns an empty object with experience initialized for profile. 400 validation or failed invitation, 401 authentication, 403 CSRF, 404 missing or inaccessible resource, 409 constraint conflict, 429 throttle. The UI uses generic errors to avoid revealing credentials and raw server details.

## Environment and verification

Windows PowerShell, Git 2.56.1, Node 26.13.1 ([LTS lifecycle](https://nodejs.org/en/about/previous-releases)), JBR 21.0.11 outside PATH. IntelliJ bundled Maven 3.9.16 and Gradle 8.11.1 wrapper distribution present off PATH. Docker, psql and corresponding services not found in PATH, standard program directories or service inventory. No system installations or global changes. [Setup, Compose, operator, migration and shutdown commands](../../../README.md).

| Check | Observed result |
|---|---|
| Sprint 00 | 126 synthetic checks passed using existing compiled classes. Sources unchanged |
| Compilation and package | Maven Wrapper 3.9.16 verify exit 0, executable jar |
| JUnit unit | 1 throttle test passed |
| JUnit integration | 6 Spring MockMvc tests passed with actual PostgreSQL 17.12. Fresh V1 and V2 applied. 7 total, no errors, failures or skips |
| Frontend | ESLint, tsc and production webpack build passed |
| Browser | 1 Playwright workflow passed in Chrome, exit 0, 23.8 seconds including setup |
| Dependencies | npm install audit and npm audit --omit=dev reported zero vulnerabilities. Full npm audit --audit-level=high also zero. ESLint 9.39.2 emitted end-of-support warning. No Maven or container CVE scan completed |
| Docker and CI | Compose, containerized invitation issuer, Testcontainers startup and hosted Actions unexecuted. Docker missing locally |
| External intelligence | deliberately disabled, zero requests, $0 |

JUnit exercises login, bad password, expiry, replay, concurrent redemption, active status, CSRF, session rotation/invalidation, ownership, profile rollback, compensation validation, contact CRUD, uniqueness including archives and a direct database rejection. MockMvc substitutes HTTP transport only. Browser uses real HTTP, Next production server, executable jar and database. Two browser contexts accepted independent invitations, completed profiles and preferences and saved contacts at the same domain. Cross-owner read and update returned 404. Archive and restore, dashboard isolation, logout and persisted employment, preferences, company and contact after API process replacement were checked. Database process restart and volume recreation were not exercised.

### Exact local reproduction

Start in a clean checkout with Chrome and JDK as above. This alternative to Docker is for synthetic testing only. The npm portable binary package carries a beta packaging label. The server itself identified as 17.12. Use a disposable database. TEST_DB_URL bypasses Testcontainers and migrations write to the supplied database. Never use a shared or production URL.

```powershell
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
# Existing Sprint 00 build, or compile per README first
& "$env:JAVA_HOME\bin\java.exe" -cp "build/classes;build/gson.jar" ProbeTest
npm.cmd install --prefix build/tools --ignore-scripts --no-fund --no-audit pg@8.23.1
npm.cmd install --prefix build/pg17-tools --ignore-scripts --no-fund --no-audit @embedded-postgres/windows-x64@17.12.0-beta.19
[guid]::NewGuid().ToString("N") | Set-Content build/pw -Encoding ascii
$pg="$PWD\build\pg17-tools\node_modules\@embedded-postgres\windows-x64\native\bin"
& "$pg\initdb.exe" -D build/pg17 -U career -A scram-sha-256 --pwfile=build/pw -E UTF8 --locale=C
if ($LASTEXITCODE) {exit 1}
& "$pg\pg_ctl.exe" -D build/pg17 -l build/postgres17.log -o "-p 55439 -h 127.0.0.1" start
$env:DB_PASSWORD=Get-Content build/pw
$env:DB_URL='jdbc:postgresql://127.0.0.1:55439/postgres'
$env:TEST_DB_URL=$env:DB_URL
$env:SECURE_COOKIE='false'
Push-Location backend
.\mvnw.cmd -B -ntp verify
Pop-Location
$env:LOCAL_JAR="$PWD\backend\target\workspace-1.0.jar"
$env:LOCAL_INVITER="$PWD\scripts\test-invite.cjs"
$env:CHROME_CHANNEL='chrome'
$env:NEXT_TELEMETRY_DISABLED='1'
Push-Location frontend
npm.cmd ci --ignore-scripts
npm.cmd run lint
npm.cmd run typecheck
npm.cmd run build
npm.cmd audit --audit-level=high
npm.cmd run e2e
Pop-Location
& "$pg\pg_ctl.exe" -D build/pg17 stop
```

The original install used npm install --ignore-scripts --no-fund to create the lockfile. Use ci to reproduce. The local issuer inserts a digest into the disposable database instead of invoking Compose. Readiness polling can emit connection refused during startup and restart. The initial browser run exposed a null new-company form. Empty object initialization fixed it. An earlier portable PostgreSQL 19 run triggered a Flyway support warning. Final runs used the pinned 17.12 version. Temporary servers stopped.

## Remaining gates and Sprint 02

Run the supplied CI on Linux and verify Compose volume restart, Docker issuer and clean Testcontainers lifecycle. Confirm image availability, review Java and image advisories, upgrade ESLint, separate database privileges, limit auth traffic at trusted ingress, test TLS cookies and set deletion and backup policy. Verify keyboard and small-screen behavior manually. Add optimistic concurrency and pagination if usage requires them. Do not infer permission for enrichment, outreach or customer data processing from these tests.
