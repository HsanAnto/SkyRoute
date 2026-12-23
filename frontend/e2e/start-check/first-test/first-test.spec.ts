import { expect, test } from '@playwright/test';
import { existsSync, writeFileSync } from 'node:fs';

// The only test of the project "start-check". It opens no page: its file says that the start step let it run.
test('the first test was reached', () => {
  const file = process.env['START_CHECK_FILE'];
  if (!file) {
    throw new Error('This test is started by start-check.spec.ts only');
  }
  writeFileSync(file, 'reached');
  expect(existsSync(file)).toBe(true);
});
