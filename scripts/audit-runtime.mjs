// Submit only public Maven coordinates, never local paths, code or credentials.
import { execFileSync } from "node:child_process";
import { join } from "node:path";
import { homedir } from "node:os";
import { readdirSync } from "node:fs";
const names = execFileSync(
  join(process.env.JAVA_HOME, "bin", "jar"),
  ["tf", "backend/target/workspace-1.0.jar"],
  { encoding: "utf8" },
)
  .split(/\r?\n/)
  .filter((x) => /^BOOT-INF\/lib\/.*\.jar$/.test(x))
  .map((x) => x.slice(13));
const queries = [];
const resolved = new Set();
const repository = process.env.MAVEN_REPOSITORY || join(homedir(), ".m2", "repository");
for (const path of readdirSync(repository, {
  recursive: true,
})) {
  const parts = path.split(/[\\/]/);
  const filename = parts.pop();
  if (!names.includes(filename)) continue;
  resolved.add(filename);
  const version = parts.pop(),
    artifact = parts.pop(),
    group = parts.join(".");
  if (!/^(org|com|io|net|jakarta|ch)\./.test(group)) continue;
  queries.push({
    package: { ecosystem: "Maven", name: group + ":" + artifact },
    version,
  });
}
for (const jar of names) {
  const tools = jar.match(/^spring-boot-jarmode-tools-([0-9.]+)\.jar$/);
  if (
    tools &&
    !queries.some(
      (q) =>
        q.package.name === "org.springframework.boot:spring-boot-jarmode-tools",
    )
  )
    queries.push({
      package: {
        ecosystem: "Maven",
        name: "org.springframework.boot:spring-boot-jarmode-tools",
      },
      version: tools[1],
    });
  if (tools) resolved.add(jar);
}
console.log(queries.length, "coordinates covering", names.length, "packaged jars");
const unresolved = names.filter((name) => !resolved.has(name));
if (unresolved.length) {
  console.error("Unresolved packaged artifacts:", unresolved.join(", "));
  process.exit(1);
}
try {
  const response = await fetch("https://api.osv.dev/v1/querybatch", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ queries }),
    signal: AbortSignal.timeout(20000),
  });
  if (!response.ok) throw Error();
  const { results } = await response.json();
  if (results.length !== queries.length) throw Error();
  for (const [i, item] of results.entries())
    if (item.vulns?.length) {
      console.log(
        queries[i].package.name,
        item.vulns.map((v) => v.id).join(","),
      );
      process.exitCode = 1;
    }
  console.log("OSV query complete");
} catch {
  console.error("OSV query unavailable");
  process.exitCode = 2;
}
