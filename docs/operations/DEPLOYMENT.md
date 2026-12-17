# Private beta deployment runbook

Status: preparation only. Public deployment is not authorized. Linux CI, Docker Compose, container scanning and real ingress remain release gates.

## Prerequisites

Linux host or supported Docker Desktop with Docker Compose v2; Git; Java 21 and Node 26 for local development; access-controlled secret storage; domain and valid TLS certificate; encrypted backup destination; and an operator able to run migration and recovery steps. Do not expose PostgreSQL. Restrict inbound traffic to HTTPS at the reverse proxy and keep API/database on private container networking.

Create unique random values for `DB_BOOTSTRAP_PASSWORD`, `MIGRATION_PASSWORD`, `RUNTIME_PASSWORD`, `SUPPRESSION_HMAC_KEY`, `ACCOUNT_RETIRE_KEY`, and `BACKUP_ENCRYPTION_KEY`; record key versions and preserve keys for recovery. Never reuse Sprint synthetic keys. Set `SECURE_COOKIE=true`. The API gets only the runtime DB password and account-action signing key. The one-shot migration job gets owner credentials and suppression material. The DB bootstrap account is not used by the API.

For a fresh volume, run `docker compose config -q` in a secure terminal, then `docker compose up --build -d`. Confirm database health, successful one-shot migration, API readiness (`/actuator/health/readiness`) and web health, and no published DB/API ports. The web port is loopback-only and should sit behind the host reverse proxy. `ops/nginx-private-beta.conf` is a sample; replace domain/certificate paths and validate on the target Nginx version. Confirm the configured trusted proxy IP exactly matches the only immediate proxy and that it overwrites forwarding headers. Pin all container images by reviewed digest before a real deployment; current Dockerfiles reference version tags and have not been vulnerability-scanned.

For an existing Sprint 03 volume, stop ingress, take and verify an encrypted backup, apply the dedicated role-upgrade procedure in README, then run migrations and recovery smoke checks. Do not replace owner credentials without rotating the database role. Failed migration must prevent API startup; inspect sanitized service status and logs without publishing environment or request values.

## Operations

Run daily backups using [BACKUP_AND_RECOVERY.md](BACKUP_AND_RECOVERY.md), monitor disk/backup freshness and migration success, and rehearse an isolated restore. Process-local authentication throttles reset on restart and are not shared across replicas; keep one API instance behind trusted ingress until a measured need justifies shared limiting. Configure alerting, host patching, certificate renewal, access review and incident contacts before inviting external beta users.

## Stop conditions

Do not onboard real users until all release gates in Sprint 04 are PASS or explicitly accepted by the accountable human operator after reviewing evidence. Current production decision is NO-GO.
