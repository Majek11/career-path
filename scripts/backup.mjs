// Stream encrypted PostgreSQL backups outside the repository.
import { spawn } from "node:child_process";
import { createCipheriv, createHash, randomBytes } from "node:crypto";
import { fileURLToPath } from "node:url";
import { open, readdir, realpath, unlink, writeFile } from "node:fs/promises";
import { join, relative, resolve, sep, isAbsolute } from "node:path";
import { BACKUP_MAGIC, deriveBackupKey } from "./backup-crypto.mjs";

const root = resolve(fileURLToPath(new URL("..", import.meta.url)));
const magic = BACKUP_MAGIC;
const key = await getKey();
const directory = process.env.BACKUP_DIR;
if (!directory) throw new Error("Set BACKUP_DIR to a protected directory outside the repository");
const outputDir = await realpath(directory);
const repo = await realpath(root);
const rel = relative(repo, outputDir);
if (rel === "" || (!rel.startsWith(`..${sep}`) && rel !== ".." && !isAbsolute(rel)))
  throw new Error("BACKUP_DIR must be outside the repository");
const retentionDays = Number(process.env.BACKUP_RETENTION_DAYS || "35");
if (!Number.isInteger(retentionDays) || retentionDays < 1 || retentionDays > 3650) throw new Error("Invalid backup retention period");
const stamp = new Date().toISOString().replace(/[-:]/g, "").replace(/\.\d{3}Z$/, "Z");
const set = `career-${stamp}`;
const completed = [];

try {
  await encryptedDump(
    ["compose", "exec", "-T", "db", "sh", "-c", 'PGPASSWORD="$MIGRATION_PASSWORD" pg_dump -Fc -U career_migrator -h 127.0.0.1 career'],
    join(outputDir, `${set}-db.enc`),
  );
  completed.push(`${set}-db.enc`);
  await encryptedDump(
    ["compose", "exec", "-T", "db", "sh", "-c", 'PGPASSWORD="$DB_BOOTSTRAP_PASSWORD" pg_dumpall --roles-only -U postgres -h 127.0.0.1'],
    join(outputDir, `${set}-roles.enc`),
  );
  completed.push(`${set}-roles.enc`);
  await applyRetention();
  process.stdout.write(`Encrypted PostgreSQL data and role backups written for ${stamp}.\n`);
} catch {
  for (const file of completed) {
    await unlink(join(outputDir, file)).catch(() => {});
    await unlink(join(outputDir, `${file}.sha256`)).catch(() => {});
  }
  throw new Error("Backup failed; no complete backup set was recorded");
}

async function encryptedDump(args, destination) {
  const child = spawn("docker", args, { cwd: root, stdio: ["ignore", "pipe", "ignore"] });
  const nonce = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", deriveBackupKey(key, "backup-encryption-v1"), nonce);
  cipher.setAAD(magic);
  const hash = createHash("sha256");
  const header = Buffer.concat([magic, nonce]);
  const file = await open(destination, "wx", 0o600);
  const write = async (buffer) => {
    hash.update(buffer);
    let offset = 0;
    while (offset < buffer.length) {
      const result = await file.write(buffer, offset, buffer.length - offset);
      offset += result.bytesWritten;
    }
  };
  try {
    await write(header);
    for await (const chunk of child.stdout) {
      const encrypted = cipher.update(chunk);
      if (encrypted.length) await write(encrypted);
    }
    const result = await new Promise((resolveCode, reject) => {
      child.once("error", reject);
      child.once("close", (code) => resolveCode(code));
    });
    if (result !== 0) throw new Error("database dump failed");
    const tail = Buffer.concat([cipher.final(), cipher.getAuthTag()]);
    await write(tail);
    await file.sync();
    const digest = hash.digest("hex");
    await writeFile(`${destination}.sha256`, `${digest}  ${destination.split(/[\\/]/).at(-1)}\n`, { flag: "wx", mode: 0o600 });
  } catch (error) {
    child.kill();
    await file.close();
    await unlink(destination).catch(() => {});
    await unlink(`${destination}.sha256`).catch(() => {});
    throw error;
  }
  await file.close();
}

async function applyRetention() {
  const cutoff = Date.now() - retentionDays * 86400000;
  for (const name of await readdir(outputDir)) {
    const match = name.match(/^career-(\d{8}T\d{6}Z)-(db|roles)\.enc(?:\.sha256)?$/);
    if (!match) continue;
    const date = new Date(`${match[1].slice(0, 4)}-${match[1].slice(4, 6)}-${match[1].slice(6, 8)}T${match[1].slice(9, 11)}:${match[1].slice(11, 13)}:${match[1].slice(13, 15)}Z`);
    if (Number.isFinite(date.getTime()) && date.getTime() < cutoff) await unlink(join(outputDir, name));
  }
}

async function getKey() {
  let value = process.env.BACKUP_ENCRYPTION_KEY;
  if (!value) {
    const env = await (await import("node:fs/promises")).readFile(join(root, ".env"), "utf8").catch(() => "");
    value = env.split(/\r?\n/).find((line) => line.startsWith("BACKUP_ENCRYPTION_KEY="))?.slice("BACKUP_ENCRYPTION_KEY=".length);
  }
  if (!value || !/^[a-fA-F0-9]{64,128}$/.test(value)) throw new Error("BACKUP_ENCRYPTION_KEY must be 32 or 64 random bytes in hex");
  return Buffer.from(value, "hex");
}
