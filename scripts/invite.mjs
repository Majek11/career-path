import { randomBytes, createHash } from "node:crypto";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { readFileSync } from "node:fs";
const email = readFileSync(0, "utf8").trim().toLowerCase();
if (!/^[a-z0-9._+-]+@[a-z0-9.-]+\.[a-z]{2,}$/.test(email) || email.length > 254)
  throw Error("Expected one email on stdin");
const code = randomBytes(32).toString("hex");
const digest = createHash("sha256").update(code).digest("hex");
const revoke = process.argv[2] === "--revoke";
if (process.argv.length > 2 && !revoke) throw Error("Unknown operation");
const input = revoke
  ? `update invitations set revoked=now() where email='${email}' and used is null and revoked is null;`
  : `insert into invitations(digest,email,expires) values ('${digest}','${email}',now()+interval '24 hours');`;
execFileSync(
  "docker",
  [
    "compose",
    "exec",
    "-T",
    "db",
    "sh",
    "-c",
    'PGPASSWORD="$MIGRATION_PASSWORD" exec psql -h 127.0.0.1 -v ON_ERROR_STOP=1 -U career_migrator -d career',
  ],
  {
    input,
    cwd: fileURLToPath(new URL("../", import.meta.url)),
    stdio: ["pipe", "ignore", "ignore"],
  },
);
if (!revoke) process.stdout.write(code + "\n");
