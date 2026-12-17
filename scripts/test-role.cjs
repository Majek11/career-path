const fs = require("fs"),
  db = new (require("../build/tools/node_modules/pg").Client)({
    host: "127.0.0.1",
    user: "career",
    database: "postgres",
    password: fs.readFileSync("build/pw", "utf8").trim(),
    port: 55439,
  });
const pw = require("crypto").randomBytes(32).toString("hex");
db.connect()
  .then(async () => {
    const exists=await db.query("select exists(select from pg_roles where rolname='career_runtime') as present");
    fs.writeFileSync("build/runtime-pw", pw, { flag: "w", mode: 0o600 });
    await db.query(
      (exists.rows[0].present ? "alter role" : "create role") +
        " career_runtime login nosuperuser nocreatedb nocreaterole password '" + pw + "'",
    );
  })
  .catch(() => (process.exitCode = 1))
  .finally(() => db.end());
