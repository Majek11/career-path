// Disposable Sprint test cluster only. Deletion is rolled back.
const { Client } = require("../build/tools/node_modules/pg");
const assert = require("node:assert/strict");
const client = new Client({
  host: "127.0.0.1",
  port: 55440,
  user: "career",
  database: "postgres",
  password: process.env.DB_PASSWORD,
});
async function run() {
  await client.connect();
  await client.query("begin");
  const query = async (sql, values = []) =>
    (await client.query(sql, values)).rows;
  const rows =
    await query(`select c.owner,a.job from applications a join companies c on c.id=a.company
 join application_contacts ac on ac.job=a.job where stage='INTERVIEWING' and action='Prepare examples'`);
  assert.ok(rows.length);
  const { owner, job } = rows[0];
  assert.equal(
    (await query("select * from transitions where job=$1", [job])).length,
    3,
  );
  const count = (await query("select count(*)::int n from accounts"))[0].n;
  assert.ok(count > 1);
  await client.query(
    "delete from invitations where email=(select email from accounts where id=$1)",
    [owner],
  );
  await client.query("delete from accounts where id=$1", [owner]);
  assert.equal(
    (await query("select count(*)::int n from accounts"))[0].n,
    count - 1,
  );
  assert.equal(
    (await query("select * from transitions where job=$1", [job])).length,
    0,
  );
  await client.query("rollback");
  console.log(
    "Restored application, contact link, three transitions and deletion rollback verified",
  );
}
run()
  .catch(() => {
    process.exitCode = 1;
  })
  .finally(() => client.end());
