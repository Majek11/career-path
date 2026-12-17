// Verify and restore an encrypted logical backup into a disposable Compose database.
import { createDecipheriv, createHash, createHmac } from "node:crypto";
import { createReadStream, createWriteStream } from "node:fs";
import { open, mkdtemp, realpath, rm, readFile } from "node:fs/promises";
import { spawn } from "node:child_process";
import { pipeline } from "node:stream/promises";
import { join, resolve, relative, sep, isAbsolute } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(fileURLToPath(new URL("..", import.meta.url)));
const file = resolve(process.argv[2] || "");
const database = process.argv[3] || "";
if (!process.argv[2] || !/^career_restore_[a-zA-Z0-9_]{1,40}$/.test(database))
  throw new Error("Usage: node scripts/restore.mjs <external-encrypted-db-file> career_restore_<name>");
const rel = relative(root, file);
if (rel === "" || (!rel.startsWith(`..${sep}`) && rel !== ".." && !isAbsolute(rel)))
  throw new Error("Backup file must be outside the repository");
const keyText = process.env.BACKUP_ENCRYPTION_KEY;
if (!keyText || !/^[a-fA-F0-9]{64,128}$/.test(keyText)) throw new Error("Set BACKUP_ENCRYPTION_KEY");
const key = Buffer.from(keyText, "hex");
const tempRoot = process.env.BACKUP_TEMP_DIR;
if (!tempRoot) throw new Error("Set BACKUP_TEMP_DIR to a protected external directory");
const safeTempRoot = await realpath(tempRoot);
const tempRel = relative(root, safeTempRoot);
if (tempRel === "" || (!tempRel.startsWith(`..${sep}`) && tempRel !== ".." && !isAbsolute(tempRel)))
  throw new Error("BACKUP_TEMP_DIR must be outside the repository");
const expected = (await readFile(`${file}.sha256`, "utf8")).trim().split(/\s+/)[0];
const hash = createHash("sha256");
for await (const chunk of createReadStream(file)) hash.update(chunk);
const actual = hash.digest("hex");
if (!/^[a-f0-9]{64}$/i.test(expected) || actual !== expected.toLowerCase()) throw new Error("Backup checksum verification failed");
const handle = await open(file, "r");
const info = await handle.stat();
if (info.size < 36) throw new Error("Backup format is invalid");
const header = Buffer.alloc(20), tag = Buffer.alloc(16);
await handle.read(header, 0, header.length, 0);
await handle.read(tag, 0, tag.length, info.size - tag.length);
await handle.close();
const magic = Buffer.from("CAREERB1");
if (!header.subarray(0, 8).equals(magic)) throw new Error("Backup format is invalid");
const encryptionKey = createHmac("sha256", key).update("backup-encryption-v1").digest();
const decipher = createDecipheriv("aes-256-gcm", encryptionKey, header.subarray(8));
decipher.setAAD(magic);
decipher.setAuthTag(tag);
const temp = await mkdtemp(join(safeTempRoot, "career-restore-"));
const dump = join(temp, "database.dump");
try {
  await pipeline(createReadStream(file, { start: 20, end: info.size - 17 }), decipher, createWriteStream(dump, { flags: "wx", mode: 0o600 }));
  const pgRestore = spawn("docker", ["compose", "exec", "-T", "db", "sh", "-c",
    'PGPASSWORD="$MIGRATION_PASSWORD" pg_restore --exit-on-error --no-owner -U career_migrator -d "$1"', "restore", database],
  { cwd: root, stdio: ["pipe", "ignore", "ignore"] });
  const input = createReadStream(dump);
  input.pipe(pgRestore.stdin);
  const code = await new Promise((resolveCode, reject) => {
    pgRestore.once("error", reject);
    pgRestore.once("close", resolveCode);
  });
  if (code !== 0) throw new Error("Database restore failed; check the isolated database and migration role");
  process.stdout.write(`Verified encrypted backup and restored it to ${database}.\n`);
} finally {
  await rm(temp, { recursive: true, force: true });
}
