// Inspect flags only. Never emit the session ID.
import { spawn } from "node:child_process";
import { join } from "node:path";
import { setTimeout as delay } from "node:timers/promises";
import assert from "node:assert/strict";
const java = spawn(
  join(process.env.JAVA_HOME, "bin", "java"),
  [
    "-jar",
    "backend/target/workspace-1.0.jar",
    "--server.address=127.0.0.1",
    "--server.port=18081",
  ],
  { env: { ...process.env, SECURE_COOKIE: "true" }, stdio: "ignore" },
);
try {
  let response;
  for (let i = 0; i < 60 && !response; i++) {
    await delay(500);
    if (java.exitCode !== null) throw Error("API startup failed");
    response = await fetch("http://127.0.0.1:18081/api/csrf").catch(() => null);
  }
  assert.equal(response?.status, 200);
  const attrs = response.headers
    .get("set-cookie")
    ?.split(";")
    .slice(1)
    .map((x) => x.trim().toLowerCase());
  for (const flag of ["secure", "httponly", "samesite=lax"])
    assert.ok(attrs?.includes(flag));
  console.log("PASS Secure HttpOnly SameSite=Lax");
} finally {
  java.kill();
}
