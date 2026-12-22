import { defineConfig } from 'vitest/config';

// Loaded by the Angular unit-test builder (angular.json, test.options.runnerConfig).
// The builder owns the compilation; this file only adds the DOM matchers and the coverage report.
export default defineConfig({
  test: {
    environment: 'jsdom',
    setupFiles: ['src/test-setup.ts'],
    restoreMocks: true,
    coverage: {
      provider: 'v8',
      reporter: ['text-summary', 'lcov'],
      reportsDirectory: 'coverage',
      // Which files count is set by the Angular builder (angular.json, test.options.coverageInclude), which
      // maps the compiled bundles back to the sources.
      // NFR12.2: 70% of all lines, 80% of the search rules, the address and the formats. Never lowered.
      thresholds: {
        lines: 70,
        '**/src/app/shared/search/**': { lines: 80 },
        '**/src/app/shared/format/**': { lines: 80 },
      },
    },
  },
});
