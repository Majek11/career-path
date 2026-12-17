# ADR 002 · Private beta sessions and data ownership

Accepted 2026-12-17 for single-instance operation.

Use Spring Security's form filter and server-side sessions. Same-origin Next.js rewrites keep the API private to Compose. Fetch a synchronizer token before each mutation including login and logout. Authentication rotates the session ID. Logout invalidates the session. The session cookie is HttpOnly, SameSite=Lax and Secure by default. Local HTTP requires an explicit exception. No client credential persistence or CORS access is needed. See the [Spring Security CSRF reference](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html).

The operator passes one address over stdin. The local issuer returns a 256-bit random code once. Store only SHA-256 of the code and bind it to the normalized address and expiry. A conditional update and account insertion share a transaction. Account passwords use salted adaptive PBKDF2 via Spring's v5.8 preset. Reject invalid sign-ins uniformly. Only disclose account details to a valid session. Enforce active status again at resource access.

Each module derives the owner from the principal. Company data queries include owner and company ID. Contact mutations select through the owned parent in the statement itself. Foreign keys, uniqueness and checks enforce structural integrity. There is no database row-level security. Keep SQL access private to these modules. Never accept an owner from the browser.

The single-process limiter shares 20 login/accept requests per observed source per minute, including successes. Behind the web proxy clients may share a bucket. Do not trust arbitrary forwarded headers. Sessions and rate counters reset on restart. Move throttling to a trusted ingress and review session storage before scaling.

Keep research notes and contacts private. Store only data the user has a right to keep. Manual addresses start unverified and can only be marked invalid. A contact preference never overrides a block. Removing a contact deletes its row. Archive retains company and contacts. Account deletion by an authorized database operator cascades through owned data. Purge invitations separately by email. Backups, database error logs, invitation records and abandoned accounts need retention limits and a deletion process before real customer rollout. Avoid logging rejected SQL parameters or browser traces. Local Compose uses one database owner for migration and runtime. Separate privileges and protect backups before deployment.
