import { defineConfig } from '@playwright/test';

// Tests the start step of the real configuration (../../playwright.config.ts). It has no start step of its own: it
// opens no page and starts the real one with a false "docker".
export default defineConfig({
  testDir: '.',
  testMatch: 'start-check.spec.ts',
  outputDir: '../../test-results/start-check',
  workers: 2,
  fullyParallel: true,
  retries: 0,
  forbidOnly: !!process.env['CI'],
  timeout: 60_000,
  reporter: 'list',
});
