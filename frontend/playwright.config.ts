import { defineConfig, devices } from '@playwright/test';

// The browser tests, against the Compose stack that is already running (README, "Tests in the browser").
//   flows/         every flow of a traveler, in both browsers
//   pages/         accessibility and layout, in Chromium
//   measurements/  sizes and times, in Chromium, one at a time and after everything else
//   first-test/    only for the test of the start step (npm run e2e:check-start)

const chromium = devices['Desktop Chrome'];

export default defineConfig({
  testDir: 'e2e',
  // Stops everything unless real Ignav calls are off; no choice of tests goes around it (NFR17.2).
  globalSetup: './e2e/support/global-setup.ts',
  outputDir: 'test-results',
  fullyParallel: true,
  workers: 2,
  // A test that fails now and then must be fixed, not hidden.
  retries: 0,
  forbidOnly: !!process.env['CI'],
  timeout: 30_000,
  globalTimeout: 6 * 60_000,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    // Never 127.0.0.1: the gateway and the Collector accept calls from this origin only.
    baseURL: 'http://localhost:4200',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'chromium', testMatch: ['flows/*.spec.ts', 'pages/*.spec.ts'], use: { ...chromium } },
    { name: 'firefox', testMatch: 'flows/*.spec.ts', use: { ...devices['Desktop Firefox'] } },
    {
      name: 'measurements',
      testMatch: 'measurements/*.spec.ts',
      dependencies: ['chromium', 'firefox'],
      workers: 1,
      use: { ...chromium },
    },
    { name: 'start-check', testMatch: 'start-check/first-test/*.spec.ts' },
  ],
});
