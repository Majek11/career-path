import { defineConfig } from "@playwright/test";
export default defineConfig({
  testDir: "tests",
  timeout: 150000,
  workers: 1,
  use: {
    actionTimeout: 10000,
    baseURL: "http://127.0.0.1:3000",
    launchOptions: { channel: process.env.CHROME_CHANNEL },
  },
  webServer: process.env.LOCAL_JAR
    ? {
        command: "npm run start -- -H 127.0.0.1",
        url: "http://127.0.0.1:3000",
        reuseExistingServer: false,
      }
    : undefined,
});
