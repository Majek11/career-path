// Local Windows Playwright helper. Uses the disposable E2E database and never prints credentials.
const fs = require("node:fs");
const crypto = require("node:crypto");
const { Client } = require("../build/tools/node_modules/pg");

const root = require("node:path").resolve(__dirname, "..");
const config = Object.fromEntries(
  fs
    .readFileSync(require("node:path").join(root, ".env"), "utf8")
    .trim()
    .split(/\r?\n/)
    .map((line) => {
      const at = line.indexOf("=");
      return [line.slice(0, at), line.slice(at + 1)];
    }),
);
const email = fs.readFileSync(0, "utf8").trim().toLowerCase();
if (!/^[a-z0-9._+-]+@example\.com$/.test(email) || email.length > 254)
  throw new Error("Expected a synthetic example.com address");
const jdbcUrl = process.env.E2E_DB_URL;
if (!jdbcUrl?.startsWith("jdbc:postgresql://"))
  throw new Error("E2E_DB_URL must identify the disposable local PostgreSQL database");
const dbUrl = new URL(jdbcUrl.replace(/^jdbc:/, ""));
const token = crypto.randomBytes(32).toString("hex");
const digest = crypto.createHash("sha256").update(token).digest("hex");
const db = new Client({
  host: dbUrl.hostname,
  port: Number(dbUrl.port || "5432"),
  database: decodeURIComponent(dbUrl.pathname.slice(1)),
  user: "career_migrator",
  password: config.MIGRATION_PASSWORD,
});
let phase = "connect";

db.connect()
  .then(() => {
    phase = "insert";
    return db.query(
      "insert into invitations(digest,email,expires) values($1,$2,now()+interval '24 hours')",
      [digest, email],
    );
  })
  .then(() => process.stdout.write(`${token}\n`))
  .catch((error) => {
    const code = typeof error?.code === "string" ? error.code : "unknown";
    const type = typeof error?.name === "string" ? error.name : "Error";
    const message = String(error?.message || "");
    const category = /URL/i.test(message)
      ? "url"
      : /SASL|SCRAM/i.test(message)
        ? "authentication-protocol"
        : /password|authentication/i.test(message)
          ? "authentication"
          : /connect|socket|refused|timeout/i.test(message)
            ? "connection"
            : "other";
    process.stderr.write(`Unable to issue synthetic browser-test invitation (${phase}:${type}:${code}:${category}).\n`);
    process.exitCode = 1;
  })
  .finally(() => db.end());
