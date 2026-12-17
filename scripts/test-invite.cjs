const { Client } = require("../build/tools/node_modules/pg"),
  crypto = require("crypto");
const db = new Client({
  host: "127.0.0.1",
  port: 55439,
  user: "career",
  database: "postgres",
  password: process.env.MIGRATION_PASSWORD || process.env.DB_PASSWORD,
});
const token = crypto.randomBytes(32).toString("hex");
db.connect()
  .then(() =>
    db.query(
      "insert into invitations(digest,email,expires) values ($1,$2,now()+interval '24 hours')",
      [
        crypto.createHash("sha256").update(token).digest("hex"),
        require("fs").readFileSync(0, "utf8"),
      ],
    ),
  )
  .then(() => {
    console.log(token);
    db.end();
  });
