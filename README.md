# career-outreach

## Sprint 02 · Opportunity tracking

[Verification, migration notes and release gates](docs/engineering/sprints/SPRINT_02.md). Live discovery remains disabled. Save a company and choose **Add opportunity**, then **Save to pipeline**. For older Compose volumes, follow the upgrade instructions in the report before startup.

## Sprint 01 · Fieldwork private beta

An invitation-only workspace for profiles, job preferences, company research and professional contacts. No intelligence provider credentials or outbound messaging are involved. See [Sprint 01 evidence and limitations](docs/engineering/sprints/SPRINT_01.md).

### Windows setup

Use Git, JDK 21, Node 26.13.1 LTS, Docker Desktop with Compose v2 and Linux containers. Maven 3.9.16 is bootstrapped by the checked-in wrapper. PostgreSQL 17.12 runs inside Compose. No system Maven, Gradle or psql required.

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
node -e "require('fs').writeFileSync('.env','DB_PASSWORD='+require('crypto').randomBytes(32).toString('hex')+'\nRUNTIME_PASSWORD='+require('crypto').randomBytes(32).toString('hex')+'\nSECURE_COOKIE=false\n',{flag:'wx'})"
docker compose up --build -d
docker compose ps
curl.exe -fsS -o NUL http://127.0.0.1:3000/api/csrf
```

Wait for the readiness command to succeed. Flyway applies versioned migrations on API startup. Add a new migration for each change. Use `docker compose restart api` to restart and `docker compose down` to stop while retaining the volume. Only the loopback web port is published. Keep Secure cookies enabled behind HTTPS outside local development.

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

For an IDE workflow, set DB_URL (JDBC), DB_PASSWORD and SECURE_COOKIE=false for a local PostgreSQL database owned by career. Run `./mvnw spring-boot:run` under backend and `npm run dev` under frontend. The frontend proxies /api to 127.0.0.1:8080 by default. Keep local development servers on trusted networks.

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
