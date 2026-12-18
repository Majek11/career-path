# career-outreach

## Sprint 04 · Stabilization

Boot 4.2.0 migration, versioned suppression keys and operational security changes are recorded in [Sprint 04](docs/engineering/sprints/SPRINT_04.md). See the [security review](docs/engineering/SECURITY_REVIEW.md), [deployment runbook](docs/operations/DEPLOYMENT.md), and [backup/recovery](docs/operations/BACKUP_AND_RECOVERY.md). Local evaluation only; deployment remains NO-GO pending Linux/Docker and recovery gates.

## Sprint 02 · Opportunity tracking

[Verification, migration notes and release gates](docs/engineering/sprints/SPRINT_02.md). Live discovery remains disabled. Save a company and choose **Add opportunity**, then **Save to pipeline**. For older Compose volumes, follow the upgrade instructions in the report before startup.

## Sprint 01 · Fieldwork private beta

An invitation-only workspace for profiles, job preferences, company research and professional contacts. No intelligence provider credentials or outbound messaging are involved. See [Sprint 01 evidence and limitations](docs/engineering/sprints/SPRINT_01.md).

### Windows setup

Use Git, JDK 21, Node 26 LTS, Docker Desktop with Compose v2 and Linux containers. Maven 3.9.16 is bootstrapped by the checked-in wrapper. PostgreSQL 17.12 runs inside Compose. The migration runner uses a dedicated, non-superuser owner; the API has a separate restricted runtime login. No system Maven, Gradle or psql required.

For missing dependencies, review the installers first. Run only the commands you need yourself in PowerShell. Docker Desktop may require Windows virtualization and WSL 2 enabled by your administrator. Start Desktop and wait for the Linux engine.

```powershell
winget install --exact --id Git.Git
winget install --exact --id EclipseAdoptium.Temurin.21.JDK
winget install --exact --id OpenJS.NodeJS.LTS --version 26.13.1
winget install --exact --id Docker.DockerDesktop
# Reopen PowerShell
git --version
java -version
node -v
docker version
docker compose version
```

### Start from repository root

Use a fresh local .env once. Never replace the password for an existing volume without rotating it in PostgreSQL too.

```powershell
if (Test-Path .env) { throw 'Keep the existing .env and skip initialization' }
node -e "const c=require('crypto'),f=require('fs');const names=['DB_BOOTSTRAP_PASSWORD','MIGRATION_PASSWORD','RUNTIME_PASSWORD','SUPPRESSION_HMAC_KEY','ACCOUNT_RETIRE_KEY','BACKUP_ENCRYPTION_KEY'];const lines=names.map(n=>n+'='+c.randomBytes(32).toString('hex'));lines.push('SUPPRESSION_KEY_VERSION=1','ACCOUNT_RETIRE_KEY_VERSION=1','SECURE_COOKIE=false');f.writeFileSync('.env',lines.join('\n')+'\n',{flag:'wx',mode:0o600})"
docker compose up --build -d
docker compose ps
curl.exe -fsS -o NUL http://127.0.0.1:3000/api/csrf
```

Wait for the readiness command to succeed. The one-shot `migrate` service applies versioned migrations and provisions versioned suppression/account-action keys before the API starts. The API process never receives `MIGRATION_PASSWORD` or `SUPPRESSION_HMAC_KEY`. Add a new migration for each schema change. Use `docker compose restart api` to restart and `docker compose down` to stop while retaining the volume. PostgreSQL has no published host port; the web port binds to loopback for local evaluation. Keep Secure cookies enabled behind HTTPS outside local development.

### Existing Sprint 03 database volumes

Back up the existing volume before changing Compose settings. Keep the old `DB_PASSWORD` entry in the existing `.env` during this one-time role migration. Add the five new secrets shown in the fresh setup above; do not replace the old owner password in place. Then start PostgreSQL and apply the role upgrade script once:

```powershell
docker compose up -d db
docker compose exec -e PGPASSWORD="$env:DB_PASSWORD" db psql -h 127.0.0.1 -U career -d postgres -v ON_ERROR_STOP=1 -f /opt/career/upgrade-roles.sql
docker compose exec -e PGPASSWORD="$env:DB_BOOTSTRAP_PASSWORD" db psql -h 127.0.0.1 -U postgres -d career -v ON_ERROR_STOP=1 -c "ALTER ROLE career NOSUPERUSER NOCREATEDB NOCREATEROLE NOLOGIN"
```

The role-upgrade script creates the bootstrap, migration and runtime logins and transfers application schema ownership to `career_migrator`, excluding extension-managed objects. The separate bootstrap connection then demotes and disables login for the former superuser `career`. Run both commands successfully before restarting the application. Record the new bootstrap credential in the operator secret store before proceeding. Migrations V8–V11 upgrade the existing V7 schema. Do not delete old suppression rows during upgrade. The old name-only suppression fingerprint is retained but no longer matched because same-company name collisions can suppress unrelated people; email and profile suppression decisions are migrated to keyed fingerprints after key provisioning.

### Invite a user

From a trusted private terminal without recording, run `(Read-Host 'Invite email') | node scripts/invite.mjs`. The script uses Compose psql and displays a single 24-hour code. Deliver it privately, never in URLs or tickets. Open http://127.0.0.1:3000/accept and enter that email, code and a new password. Use /login afterward. No public invitation issuer exists. Sign in again after restarting the API.

### Verification

Use a disposable Compose project for browser tests, with no other instance on port 3000. The test creates synthetic users and restarts the API. Run the following with Docker running and a local .env.

```powershell
Push-Location backend
.\mvnw.cmd -B -ntp verify
Pop-Location
Push-Location frontend
npm.cmd ci
npm.cmd run lint
npm.cmd run typecheck
npm.cmd run build
npm.cmd audit
npx.cmd playwright install chromium
Pop-Location
$env:COMPOSE_PROJECT_NAME='career-e2e'
docker compose up -d --build
Push-Location frontend
npm.cmd run e2e
Pop-Location
docker compose down
Remove-Item Env:COMPOSE_PROJECT_NAME
```

For an IDE workflow, run the backend with explicit process environment variables; Compose's `.env` file is not automatically loaded by Maven. Use a local PostgreSQL instance with the restricted `career_runtime` login and provisioned security keys. In PowerShell, for example:

```powershell
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/career'
$env:DB_USER='career_runtime'
$env:DB_PASSWORD='<runtime password>'
$env:ACCOUNT_RETIRE_KEY='<provisioned hex key>'
$env:ACCOUNT_RETIRE_KEY_VERSION='1'
$env:SECURE_COOKIE='false' # loopback development only
Push-Location backend
.\mvnw.cmd spring-boot:run
Pop-Location
```

Set these values from a trusted secret store rather than committing them. The backend requires `DB_URL` and `DB_PASSWORD` because its restricted-role and key readiness preflight runs before Spring resolves application properties. Then run `npm run dev` under `frontend`; it proxies `/api` to `127.0.0.1:8080` by default. Keep local development servers on trusted networks.

## Sprint 00 archive

A future workspace for job seekers. Sprint 00 evaluates Monid with a standalone Java metadata probe. [Feasibility and decision](docs/engineering/sprints/SPRINT_00.md) · [Capability matrix](docs/engineering/PROVIDER_CAPABILITY_MATRIX.md) · [Design](docs/architecture/PROVIDER_ARCHITECTURE.md) · [Vision](docs/product/PRODUCT_VISION.md)

## Offline verification

Use PowerShell from the repository root with JDK 21. Adjust JAVA_HOME below to your installation. Place [Gson 2.11.0](https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar) in build/gson.jar first (create build if needed). The commands verify the pinned binary. No key or network required for tests.

```powershell
$env:JAVA_HOME="$HOME\.jdks\jbr-21.0.11"
$jar='build/gson.jar'
if ((Get-FileHash $jar).Hash -ne '57928D6E5A6EDEB2ABD3770A8F95BA44DCE45F3B23B7A9DC2B309C581552A78B') { throw 'Unexpected jar' }
& "$env:JAVA_HOME\bin\javac.exe" --release 21 -proc:none -cp $jar -d build/classes probe/Probe.java probe/ProbeTest.java
if ($LASTEXITCODE) { throw 'Compilation failed' }
& "$env:JAVA_HOME\bin\java.exe" -cp "build/classes;$jar" ProbeTest
```

Expect 126 checks. Fixtures are embedded in ProbeTest. A failed assertion exits nonzero.

## Optional metadata verification — blocked for Sprint 00

Only after independent confirmation that all metadata requests are free and a workspace spending block is active, use a dedicated shell with MONID_API_KEY injected by the operator. After compiling, set MONID_LIVE to metadata, MONID_FREE_METADATA to confirmed and MONID_REQUEST_BUDGET to 4 for one invocation of `& "$env:JAVA_HOME\bin\java.exe" -cp "build/classes;$jar" Probe`. Close the shell afterward. The flags attest to external controls, they cannot enforce provider pricing.

Default budget zero. Only four permits allow the sequence of wallet, generic discovery, static Ploid /search inspection and wallet comparison. No run route, redirects or application retries. Counts are per process and per client send. Early termination may prevent reconciliation. CHANGED means balance drift, regardless of cause. OK validates selected fields only. Never enable HTTP debug logging.
