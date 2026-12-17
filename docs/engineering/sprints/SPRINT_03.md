# Sprint 03 · Professional outreach · 2026-12-17

## Decision

**Local evaluation: GO. Production release: NO-GO.**

Two synthetic users completed the full outreach workflow in Chrome. No message left the application. No live provider requests occurred and provider expenditure was **$0**. Docker Compose, Linux CI, Testcontainers, container scanning and managed production ingress remain unverified because this environment has no Docker engine, WSL distribution or configured Git remote.

## Delivered workflow

Contacts remain in the existing company contacts module. Contact role covers recruiter, talent acquisition, human resources, engineering manager, technical lead, head of engineering, CTO and other. The contact form records current company through its parent, professional title, profile, email, relevance, source, HTTPS evidence link, observation date, preference, verification and a fixed USER provenance. A syntactically valid work address remains UNVERIFIED. There is no enrichment or verification connector.

The Contacts workspace filters roles and searches the user's saved contacts. From a contact, select a company, optional opportunity, channel and one of six deterministic templates. The plain text draft uses available profile facts, skills, links, company and contact details, selected opportunity and explicitly supplied context. Empty values are omitted. A job template requires a real owned opportunity. Draft text is editable. Review progresses DRAFT → APPROVED → EXPORTED. Copy or download is local only. It does not mark communication. An explicit separate action records CONTACTED. Replies, interest, decline, next steps, follow-up dates, close and archive remain user-recorded events.

A follow-up after no response is available only while CONTACTED. Reply or interest invalidates that uncontacted follow-up. Decline permanently blocks matching identities in the user's workspace. New drafts are rejected for blocked, removed, invalid-email or incompatible-preference contacts. Contact deletion turns linked conversations into archived historical records with contact details detached.

## Contact suppression and deletion

V6 classifies existing rows as USER. Lowercased work email and normalized LinkedIn profile are unique per owner. A SHA-256 keyed identifier stores suppression fingerprints for normalized email, profile and same-company name. The key is the owner's immutable UUID plus the identity string. A blocked contact's fingerprints survive removal, and matching records are automatically blocked. A blocked record cannot be unblocked by updates. This small beta policy deliberately makes deletion of one identity's suppression impossible without deleting the entire account. Suppression records cascade on account deletion. Reconcile the UX and retention policy before real customer data.

V6 also creates company scoped conversation, draft snapshots and immutable-per-version history. V7 resets an exported draft to DRAFT when its recipient changes and repairs previous exported-but-changed records during migration. Approval is invalidated when approved content or recipient changes. Repeated exports of unchanged, approved content return the same snapshot. Export after recipient change requires another approval. Contacted state is only written by an explicit action. Migration lock order is contact then conversation to avoid inversion with contact updates.

Account retirement requires the current password and explicit DEACTIVATE or DELETE. It purges account invitations and invalidates the session. Deactivation disables later sign-in while retaining workspace data. Deletion cascades company records, contacts, suppression, opportunities, applications, application histories, conversations and outreach snapshots. No separate customer identity keys remain. The database recovery drill verified outreach snapshots on a restored local copy and rolled a synthetic deletion back. Production deletion, encrypted backup retention, key custody and replay after recovery are unverified.

## Provider boundaries

The new contact capability catalog names people discovery, public profile enrichment, work email enrichment and work email verification. Each accepts an owned local ID as intent and fails closed. All four capabilities have an empty enabled set. No remote endpoint, speculative DTO, API key, HTTP transport or live switch was introduced. The product remains fully usable manually. Greenhouse's existing listing adapter also remains disabled. Monid usage and paid requests remain at zero.

## Security and operations

### Spring advisories

The resolved runtime is Spring Framework 6.2.19 under Boot 3.5.16. OSV confirmed these findings affect 6.2.0 through 6.2.19:

- [CVE-2026-59281](https://spring.io/security/cve-2026-59281) affects escaped binding error rendering. This application uses REST responses and does not render Spring form errors.
- [CVE-2026-47890](https://spring.io/security/cve-2026-47890) affects SSE view fragments. No SSE emitters, fragment rendering, reactive streaming or event-stream routes were found.
- [CVE-2026-47884](https://spring.io/security/cve-2026-47884) concerns XsltView SSRF/RCE with a broad view mapping. This application has no Spring view controller, XsltView or MVC catch-all.

The JavaScript catch-all is a Next.js route and its backend rewrites are under /api. Those mappings do not select Spring views. These are compensating observations, not a patched framework version or clean security clearance. The advisories list 6.2.20 as Enterprise Support Only, and 7.0.9 as the upstream OSS fix. A Spring 7 jump is unverified. CI contains a source guard for Spring rendering features. Reassess on dependency updates and before adding any MVC view, streaming, or reactive endpoint.

The earlier dependency findings for PostgreSQL JDBC, Jackson, Tomcat and Log4j remain pinned to updated releases. Final OSV batch still reported the three Spring advisories. `npm audit --audit-level=high` reported zero findings. Maven/build plugin and container image scanning was unavailable.

### Credentials and access

Flyway now runs as a short-lived Compose migration job. Its owner password is passed only to that job. The API rejects startup if migration variables are present and verifies at startup that its login is the restricted career_runtime role, with no superuser, role creation, database creation, public-schema creation or accounts DELETE. Fresh setup provisions the runtime role before migrations. Existing volumes need the manual grant upgrade documented in the README. Account deletion is a narrowly scoped SECURITY DEFINER routine. Outreach history writes use a fixed SECURITY DEFINER trigger.

The rate limiter ignores forwarded headers unless TRUSTED_PROXY exactly matches the immediate peer. It accepts one syntactically valid X-Real-IP header, validates IPv4 octets and normalizes addresses. A local HTTPS proxy test presented 21 different spoofed addresses through the trusted proxy. The first 20 requests were limited under the actual client IP and request 21 received 429. This limiter still lives in process memory and resets on restart. A production ingress must replace client-supplied forwarding headers.

The local API enforced Secure, HttpOnly and SameSite=Lax cookies. CSRF and logout retain prior behavior. TLS was validated using a one-use loopback HTTPS proxy and temporary certificate under ignored build output. This does not validate a production certificate, edge termination or managed reverse proxy.

No raw email address, session ID or message body is written to new application logs. No provider captures or real personal information were used in tests.

## HTTP contract

All routes use the authenticated same-origin /api session and CSRF token for writes. Stale versions return 412. Ownership failures return 404.

| Route | Behavior |
|---|---|
| GET /contacts/workspace via GET /outreach/contacts | Owned contacts with role, source, evidence, provenance and verification |
| POST /outreach | Create a manual template draft from owned company, contact and optional opportunity |
| GET /outreach | Owned conversations ordered by archive, next follow-up and modification |
| GET /outreach/{id} | Draft, relationship, status and full version history |
| POST /outreach/{id} | Versioned EDIT, APPROVE, EXPORT, DISCARD, CONTACTED, FOLLOW_UP, SCHEDULE, REPLIED, INTERESTED, DECLINED, CLOSE and ARCHIVE actions |
| POST /account/retire | Password plus DEACTIVATE or DELETE |

An export returns the current subject and body and changes review to EXPORTED. Repeated exports of the same snapshot return it again. No route transmits a message. CONTACTED requires an EXPORTED draft and can only be recorded once. Follow-up context, recipient, content and contact relationships remain scoped by company ownership.

## Verification

| Check | Result |
|---|---|
| Sprint 00 | Existing compiled fixture suite: 126 checks passed |
| Maven Wrapper | `mvnw.cmd -B -ntp verify`, PostgreSQL 17.12, **23 JUnit tests passed**, no failures/errors/skips |
| Migration upgrade | Existing V5 database advanced to V7 |
| Fresh database | Separate empty database, all seven Flyway migrations applied by the owner-only migration process |
| Runtime role | Application started with runtime-only credentials. Restricted database login checked at startup |
| Frontend | ESLint 10.17.0, TypeScript and production Next webpack build passed |
| Playwright | **1 two-user end-to-end test passed**, 26.2 seconds, local Next production server, Spring API and PostgreSQL |
| HTTPS and throttling | Local HTTPS proxy verified certificate, Secure/HttpOnly/SameSite and forwarded-address spoof resistance |
| Recovery | Cold-copy restore script extended to assert stored outreach history; historical records are retained |
| OSV | 46 runtime coordinates checked. Three reachable-library advisories remain |
| npm | Zero high-severity findings |
| Linux CI, Docker, Testcontainers | Not run; no engine or WSL distribution available |
| Container image scan | Not run; requires container tooling |
| Production SMTP or external message | None |
| Paid or live provider activity | None, $0 |

Backend tests cover all contact roles and USER provenance, unverified email state, contact deduplication, invalid verification rejection, suppression after delete/recreate, six deterministic templates and missing context, provider capability fail-closed behavior, cross-user and cross-company IDs, export versus contact activity, approval invalidation, recipient change, concurrent approval, duplicate contact event prevention, declined-contact suppression, follow-up and reply transitions, append-only snapshots, retirement and cascades. MockMvc tests exercise actual PostgreSQL but use fixture transports. Browser testing uses synthetic contacts and no external messaging.

Exact successful browser command with a running isolated PostgreSQL instance and the test-only invitation script:

```powershell
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
$env:DB_URL='jdbc:postgresql://127.0.0.1:55439/postgres'
$env:DB_USER='career_runtime'
$env:DB_PASSWORD=Get-Content build/runtime-pw
$env:SECURE_COOKIE='false'
$env:LOCAL_JAR="$PWD\backend\target\workspace-1.0.jar"
$env:LOCAL_INVITER="$PWD\scripts\test-invite.cjs"
$env:CHROME_CHANNEL='chrome'
$env:NEXT_TELEMETRY_DISABLED='1'
Push-Location frontend
npm.cmd run e2e
Pop-Location
```

The local migration, Maven, frontend, OSV, npm, HTTPS and recovery commands are recorded in the prior report and scripts. Docker and hosted CI commands were not represented as executed.

## Blockers and Sprint 04

Local implementation is usable for small invited-group evaluation. Production remains blocked pending a supported Spring security upgrade or formal acceptance and remediation plan, Linux CI, Docker startup and upgrade verification, container scanning, production TLS and proxy validation, encrypted backups, deletion retention policy and a repeatable operational recovery drill.

Sprint 04 should close the framework support gap, add database backup automation and deletion retention, execute Linux/Docker CI, improve contact workflow pagination if needed, and review consent and policy for any real provider or customer data. Keep all external send and enrichment routes disabled until separately authorized.
