// Creates disposable local-only keys after Flyway has applied V8.
const fs = require("node:fs");
const { Client } = require("../build/tools/node_modules/pg");
const ensure = (path) => {
  const value = path.includes("suppression") ? "b".repeat(64) : "a".repeat(64);
  try {
    const existing = fs.readFileSync(path, "utf8").trim();
    if (existing !== value) throw new Error("Unexpected local test key file");
    return existing;
  } catch (error) {
    if (error.code !== "ENOENT") throw error;
    fs.writeFileSync(path, value + "\n", { flag: "wx", mode: 0o600 });
    return value;
  }
};
const suppression = ensure("build/test-suppression-key");
const retirement = ensure("build/test-retirement-key");
const client = new Client({
  host: "127.0.0.1",
  port: 55439,
  user: "career",
  database: "postgres",
  password: fs.readFileSync("build/pw", "utf8").trim(),
});
client
  .connect()
  .then(async () => {
    await client.query(
      "insert into suppression_keyring(version,secret) values(1,decode($1,'hex')) on conflict do nothing",
      [suppression],
    );
    await client.query(
      "insert into account_action_keyring(version,secret) values(1,decode($1,'hex')) on conflict do nothing",
      [retirement],
    );
    const valid = await client.query(
      "select exists(select from suppression_keyring where version=1 and secret=decode($1,'hex')) and exists(select from account_action_keyring where version=1 and secret=decode($2,'hex')) as ok",
      [suppression, retirement],
    );
    if (!valid.rows[0].ok) throw new Error("Test key version mismatch");
    await client.query("select rekey_suppression()");
  })
  .catch(() => {
    process.exitCode = 1;
  })
  .finally(() => client.end());
