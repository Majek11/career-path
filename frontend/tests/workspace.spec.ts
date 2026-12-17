import { test, expect, Page } from "@playwright/test";
import { execFileSync, spawn, ChildProcess } from "node:child_process";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import path from "node:path";
const local = process.env.LOCAL_JAR;
let service: ChildProcess | undefined;
async function ready() {
  if (local)
    service = spawn(
      path.join(process.env.JAVA_HOME!, "bin", "java"),
      ["-jar", local, "--server.address=127.0.0.1"],
      { stdio: "ignore" },
    );
  await expect
    .poll(
      async () =>
        fetch("http://127.0.0.1:3000/api/csrf")
          .then((r) => r.status)
          .catch(() => 0),
      { timeout: 60000 },
    )
    .toBe(200);
}
test.afterAll(() => {
  service?.kill();
});
const pass = "sample-pass-012345";
async function join(p: Page) {
  const email = randomUUID() + "@example.com";
  const token = execFileSync(
    process.execPath,
    [process.env.LOCAL_INVITER || "../scripts/invite.mjs"],
    { input: email, encoding: "utf8" },
  ).trim();
  await p.goto("/accept");
  await p.getByLabel("Invitation code").fill(token);
  await p.getByLabel("Email").fill(email);
  await p.getByLabel("Password").fill(pass);
  await p.getByText("Create account").click();
  await p.getByLabel("First name").fill("Demo");
  await p.getByLabel("Last name").fill("Tester");
  await p.getByLabel("Years of experience").fill("4");
  await p.getByText("+ Add role").click();
  await p.getByLabel("Company *").fill("Example");
  await p.getByLabel("Position").fill("Engineer");
  await p.getByLabel("Start date").fill("2021-01-01");
  await p.getByLabel("Current role").check();
  await p.getByText("Continue to preferences").click();
  await p.getByLabel("Target titles").fill("Developer");
  await p.getByText("Save preferences").click();
  await expect(p.getByText("Preferences saved.")).toBeVisible();
  return email;
}
test("private workspaces survive API restart", async ({ page, browser }) => {
  await ready();
  const email = await join(page);
  const cookie = (await page.context().cookies()).find(
    (c) => c.name === "JSESSIONID",
  );
  expect(cookie?.httpOnly).toBe(true);
  expect(cookie?.sameSite).toBe("Lax");
  await page.getByRole("link", { name: "Companies" }).click();
  await page.getByText("+ Save company").click();
  await page.getByLabel("Company name").fill("Example Studio");
  await page.getByLabel("Website").fill("https://example.com");
  await page.getByRole("button", { name: "Save company" }).click();
  await page.getByText("+ Add contact").click();
  const url = page.url();
  await page.getByLabel("Full name").fill("Sample Person");
  await page.getByLabel("Source").fill("Manual");
  await page.getByLabel("Work email").fill("person@example.com");
  await page.getByText("Save contact").click();
  await expect(page.getByText("Sample Person")).toBeVisible();
  await page.getByText("Archive company").click();
  await page.getByText("Restore company").click();
  await expect(page.getByText("Archive company")).toBeVisible();
  const other = await browser.newPage({ baseURL: "http://127.0.0.1:3000" });
  await join(other);
  const route = "/api" + new URL(url).pathname;
  const csrf = (await (await other.request.get("/api/csrf")).json()).token;
  expect((await other.request.get(route)).status()).toBe(404);
  expect((await other.request.get(route + "/contacts")).status()).toBe(404);
  expect(
    (
      await other.request.put(route, {
        headers: { "X-CSRF-TOKEN": csrf },
        data: {
          website: "https://example.com",
          name: "Other",
          status: "ARCHIVED",
        },
      })
    ).status(),
  ).toBe(404);
  await other.goto("/companies");
  await expect(other.getByText(/No companies here/)).toBeVisible();
  await other.getByText("+ Save company").click();
  await other.getByLabel("Company name").fill("Separate Studio");
  await other.getByLabel("Website").fill("https://www.example.com");
  await other.getByRole("button", { name: "Save company" }).click();
  await expect(other.getByText("No contacts saved.")).toBeVisible();
  await other.getByText("+ Add contact").click();
  await other.getByLabel("Full name").fill("Second Contact");
  await other.getByLabel("Source").fill("Manual");
  await other.getByLabel("Do not contact").check();
  await other.getByText("Save contact").click();
  await expect(other.getByText("Second Contact")).toBeVisible();
  await page.getByText("Career board · Greenhouse").click();
  await page.getByLabel("Greenhouse board identifier").fill("demo");
  await page.getByText("Associate board").click();
  await expect(page.getByText("Associate board")).toBeHidden();
  await page.getByText("Career board · Greenhouse").click();
  await expect(page.getByText(/demo · DISABLED/)).toBeVisible();
  await page.getByText("+ Add opportunity").click();
  await page.getByLabel("Job title").fill("Developer");
  await page.getByText("Save opportunity").click();
  await expect(page.getByText(/Preference alignment · 30/)).toBeVisible();
  const job = page.url();
  await page.getByText("Save to pipeline").click();
  await page.getByRole("combobox", { name: "Stage" }).selectOption("APPLIED");
  await page.getByLabel("Sample Person").check();
  await page.getByLabel("Next action").fill("Prepare examples");
  await page.getByLabel("Follow-up date").fill("2030-01-01");
  await page.getByText("Update application").click();
  await expect(page.getByText(/SAVED → APPLIED/)).toBeVisible();
  await page
    .getByRole("combobox", { name: "Stage" })
    .selectOption("INTERVIEWING");
  await page.getByText("Update application").click();
  await expect(page.getByText(/APPLIED → INTERVIEWING/)).toBeVisible();
  expect(
    (await other.request.get("/api" + new URL(job).pathname)).status(),
  ).toBe(404);
  await other.close();
  if (service) {
    const ended = once(service, "exit");
    service.kill();
    await ended;
  } else execFileSync("docker", ["compose", "restart", "api"], { cwd: ".." });
  await ready();
  await page.goto("/login");
  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password").fill(pass);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByText("Looking for Developer")).toBeVisible();
  await expect(page.locator("article b")).toHaveText(["1", "1"]);
  await page.getByRole("link", { name: "Applications", exact: true }).click();
  await page.getByRole("link", { name: /Developer · Example Studio/ }).click();
  await expect(page.getByText(/APPLIED → INTERVIEWING/)).toBeVisible();
  await expect(page.getByLabel("Sample Person")).toBeChecked();
  await expect(page.getByLabel("Next action")).toHaveValue("Prepare examples");
  await page.goto(url);
  await expect(page.getByText("Sample Person")).toBeVisible();
  await expect(page.getByText("Archive company")).toBeVisible();
  await page.getByRole("link", { name: "Profile" }).click();
  await expect(page.getByLabel("Position")).toHaveValue("Engineer");
  await page.getByText("Sign out").click();
  await expect(page.getByText("Welcome back")).toBeVisible();
});
