import { defineConfig } from "@playwright/test";
const port = Number(process.env.E2E_PORT || "3000");
const baseURL = process.env.E2E_BASE_URL || `http://127.0.0.1:${port}`;
export default defineConfig({
  testDir: "tests",
  timeout: 150000,
  workers: 1,
  use: {
    actionTimeout: 10000,
    baseURL,
    launchOptions: { channel: process.env.CHROME_CHANNEL },
  },
  // The local test starts Next.js as a directly owned child process so teardown
  // can reap it on Windows. Compose owns the server in CI.
  webServer: undefined,
});
