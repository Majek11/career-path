// One-use loopback TLS proxy. No global trust-store modifications.
import { createServer, request } from "node:https";
import { request as upstream } from "node:http";
import { randomBytes } from "node:crypto";
import { spawn, execFileSync } from "node:child_process";
import { readFileSync, mkdtempSync } from "node:fs";
import { join } from "node:path";
import { once } from "node:events";
import { setTimeout as wait } from "node:timers/promises";
import assert from "node:assert/strict";

const host = "127.0.0.1",
  dir = mkdtempSync("build/https-"),
  store = join(dir, "test.p12");
const passphrase = randomBytes(32).toString("hex");
const tool = (...args) =>
  execFileSync(
    join(process.env.JAVA_HOME, "bin", "keytool"),
    [
      ...args,
      "-keystore",
      store,
      "-storepass:env",
      "TEMP_STORE_PASSWORD",
      "-alias",
      "loopback",
    ],
    {
      env: { ...process.env, TEMP_STORE_PASSWORD: passphrase },
      stdio: ["ignore", "pipe", "ignore"],
    },
  );
tool(
  "-genkeypair",
  "-keyalg",
  "RSA",
  "-dname",
  "CN=localhost",
  "-ext",
  "SAN=ip:127.0.0.1",
  "-validity",
  "1",
  "-storetype",
  "PKCS12",
);
const ca = tool("-exportcert", "-rfc");
let source = "192.0.2.1";
const proxy = createServer(
  { pfx: readFileSync(store), passphrase },
  (req, res) => {
    if (!["/api/csrf", "/api/accept"].includes(req.url)) {
      res.writeHead(404).end();
      return;
    }
    const target = upstream(
      {
        host,
        port: 18083,
        path: req.url,
        method: req.method,
        headers: { ...req.headers, "x-real-ip": source },
      },
      (r) => {
        res.writeHead(r.statusCode, r.headers);
        r.pipe(res);
      },
    );
    target.on("error", () => res.writeHead(503).end());
    req.pipe(target);
  },
);
const java = spawn(
  join(process.env.JAVA_HOME, "bin", "java"),
  [
    "-jar",
    "backend/target/workspace-1.0.jar",
    "--server.address=" + host,
    "--server.port=18083",
  ],
  {
    env: { ...process.env, SECURE_COOKIE: "true", TRUSTED_PROXY: host },
    stdio: "ignore",
  },
);
function call(headers) {
  return new Promise((resolve, reject) => {
    const r = request(
      {
        host,
        port: proxy.address().port,
        ca,
        method: headers ? "POST" : "GET",
        headers,
        path: headers ? "/api/accept" : "/api/csrf",
      },
      async (response) => {
        let body = "";
        for await (const chunk of response) body += chunk;
        resolve({
          status: response.statusCode,
          headers: response.headers,
          body,
        });
      },
    );
    r.on("error", reject);
    r.end(headers ? "{}" : undefined);
  });
}
try {
  proxy.listen(0, host);
  await once(proxy, "listening");
  let first;
  for (let i = 0; i < 60; i++) {
    await wait(500);
    if (java.exitCode !== null) throw Error("Server startup failed");
    first = await call();
    if (first.status === 200) break;
  }
  assert.equal(first.status, 200);
  const [cookie, ...attrs] = first.headers["set-cookie"][0].split(/; */);
  for (const flag of ["Secure", "HttpOnly", "SameSite=Lax"])
    assert.ok(attrs.includes(flag));
  const headers = {
    cookie,
    "content-type": "application/json",
    "content-length": 2,
    "x-csrf-token": JSON.parse(first.body).token,
  };
  // Invalid empty input never creates an account. Client-supplied addresses must not change the proxy bucket.
  for (let i = 1; i <= 21; i++)
    assert.equal(
      (await call({ ...headers, "x-real-ip": "192.0.2." + i })).status,
      i <= 20 ? 400 : 429,
    );
  source = "192.0.2.2";
  assert.equal((await call(headers)).status, 400);
  console.log(
    "PASS loopback HTTPS, secure cookie attributes, trusted ingress throttling",
  );
} finally {
  proxy.close();
  java.kill();
}
