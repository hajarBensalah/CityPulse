import { defineConfig, devices } from '@playwright/test';

/**
 * One smoke test against the app served by the Vite dev server, which proxies
 * to the local Spring Boot backend (:8083). Start the backend first:
 *   (in backend/)  ./mvnw -pl app spring-boot:run
 * then:
 *   npm run test:e2e
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 30_000,
  expect: { timeout: 10_000 },
  fullyParallel: true,
  reporter: [['list']],
  use: {
    baseURL: 'http://localhost:5173',
    trace: 'on-first-retry',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    command: 'npm run dev',
    url: 'http://localhost:5173',
    reuseExistingServer: !process.env.CI,
    timeout: 60_000,
  },
});
