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
    fs.writeFileSync("build/runtime-pw", pw, { flag: "wx" });
    await db.query(
      "create role career_runtime login nosuperuser nocreatedb nocreaterole password '" +
        pw +
        "'",
    );
  })
  .catch(() => (process.exitCode = 1))
  .finally(() => db.end());
