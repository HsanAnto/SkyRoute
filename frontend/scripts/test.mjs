// Runs the Angular unit-test builder (Vitest). Accepts Vitest's `--run` flag, which `ng test` does not know,
// and turns it into `--watch=false`, so `npm run test -- --run` gives a single run as in other Vitest projects.
import { spawnSync } from 'node:child_process';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const ngCli = require.resolve('@angular/cli/bin/ng.js');

const args = process.argv.slice(2).map((arg) => (arg === '--run' ? '--watch=false' : arg));
const result = spawnSync(process.execPath, [ngCli, 'test', ...args], { stdio: 'inherit' });

if (result.error) {
  console.error(result.error.message);
  process.exit(1);
}
process.exit(result.status ?? 1);
