# Backup and recovery procedure

Status: operator procedure for evaluation; production use requires a controlled secret store and a successful isolated drill. Do not place backup files or keys in this repository.

## Proposed objectives

- Private beta target RPO: 24 hours, provided a daily encrypted backup is copied off-host.
- Private beta target RTO: 4 hours, including operator access, restore, reconciliation and smoke checks.
- These are proposed targets, not measured service guarantees. Record actual elapsed time during each drill.

## Create and verify a backup

Use an external directory on an encrypted, access-controlled volume. Set `BACKUP_DIR` to that directory and supply `BACKUP_ENCRYPTION_KEY` through the operator secret store/environment. The key must be 32 or 64 random bytes in hex and backed up separately. The backup script reads `.env` only as a local-development fallback; production should inject the key.

```powershell
$env:BACKUP_DIR='D:\career-backups'
node scripts/backup.mjs
Get-ChildItem $env:BACKUP_DIR
```

The script writes encrypted custom-format data and encrypted role definitions with SHA-256 sidecars, refuses a directory inside the repository, and removes files older than `BACKUP_RETENTION_DAYS` (default 35). Confirm both files and sidecars exist and copy the completed set to a separate protected location. Encryption is AES-256-GCM with purpose-separated key derivation; the sidecar detects transfer corruption, while GCM authenticates content. Keep the key apart from the backup.

## Isolated restore drill

Use a disposable Compose project and database volume. Create an empty database named `career_restore_<shortname>` owned by `career_migrator`; do not target `career`. Verify the encrypted file and restore using:

```powershell
$env:BACKUP_ENCRYPTION_KEY='<retrieve from secret store; do not paste into logs>'
$env:BACKUP_TEMP_DIR='D:\career-restore-temp'
node scripts/restore.mjs 'D:\career-backups\career-<stamp>-db.enc' career_restore_drill
```

The command checks the sidecar checksum and streams authenticated decryption to a mode-restricted temporary file in the protected `BACKUP_TEMP_DIR`; it will not begin `pg_restore` until authentication succeeds. Keep this temp directory on encrypted storage and clean it after the drill. It requires Docker Compose and an empty isolated target. It does not restore roles. Provision roles from the reviewed role procedure or restore them manually after review; never blindly replay a superuser role dump into a shared environment. Confirm Flyway schema version, row counts and synthetic sentinel records for accounts, profile/preferences, companies/contacts, opportunities, application transitions, outreach history and suppression. Then test login, access boundaries and deletion reconciliation. Record start/end time, tool versions and outcome without copying personal rows into the report.

## Deleted-account reconciliation

Account deletion inserts only the account UUID into an append-only database ledger. After every deletion, export this ledger to a protected external location and retain it at least as long as any backup that may contain those accounts. Current export is operator-triggered; a gap between deletion and export can permit resurrection from an older backup. This is a production gate.

Run the `migrate` image with `export-deletions <external-path>` and `reconcile-deletions <external-path>`. Both require the migration credential and `BACKUP_ENCRYPTION_KEY`; export refuses overwrite and repository paths. During restore, reconcile the latest authenticated ledger before allowing user access. The ledger stores UUIDs and deletion timestamps only. Account IDs are not direct personal fields, but remain linkable operational data and need access and retention controls.

```powershell
$env:LEDGER_DIR='D:\career-ops'
New-Item -ItemType Directory -Force $env:LEDGER_DIR | Out-Null
docker compose run --rm --volume "${env:LEDGER_DIR}:/secure" migrate export-deletions /secure/deletion-ledger.enc
docker compose run --rm --volume "${env:LEDGER_DIR}:/secure" migrate reconcile-deletions /secure/deletion-ledger.enc
```

`migrate` uses the production service image entrypoint. The bind-mounted directory is external to the repository and exists at `/secure` in the short-lived container. Never pass secrets on the command line. Verify that the restored account is absent and cannot authenticate before opening ingress.

## Limitations

Backup creation/restoration has not been executed in Docker in this environment. The Java deletion ledger and scripts require isolated integration verification. Retention deletion is filename/time based; off-host copies need an equivalent independently reviewed retention policy. Protect host access, encryption keys, role dumps and restore environment.
