import { defineConfig } from "@playwright/test";
const baseURL = "http://127.0.0.1:5177";
export default defineConfig({
  testDir: "tests",
  use: {
    baseURL,
    launchOptions: { executablePath: process.env.CHROMIUM_PATH || undefined },
  },
  webServer: {
    command: "npm run dev -- --port 5177 --strictPort",
    url: baseURL,
  },
  projects: [
    { name: "desktop" },
    { name: "mobile", use: { viewport: { width: 375, height: 812 } } },
  ],
});
