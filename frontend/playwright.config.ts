import { defineConfig, devices } from "@playwright/test";

// The production build against a stand-in API: no backend, database or Docker (e2e/mock-api.mjs).
// Build first with NEXT_PUBLIC_API_URL=http://127.0.0.1:18081 (npm run test:e2e does).
const web = "http://127.0.0.1:3101";
const api = "http://127.0.0.1:18081";

export default defineConfig({
  testDir: "e2e",
  fullyParallel: true,
  workers: 4, // more browsers than this and a slow machine times out on the accessibility scans
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? [["github"], ["list"]] : "list",
  use: { ...devices["Desktop Chrome"], baseURL: web, contextOptions: { reducedMotion: "reduce" }, trace: "retain-on-failure" },
  webServer: [
    { command: "node e2e/mock-api.mjs", url: `${api}/actuator/health` },
    { command: "npx next start -H 127.0.0.1 -p 3101", url: web, env: { NEXT_PUBLIC_API_URL: api } },
  ],
});
