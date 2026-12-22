import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { dirname, join } from 'node:path';

const CALLS_ARE_OFF = 'PASS  real Ignav calls are off';
const TIME_LIMIT_MS = 30_000;

/**
 * Ends with an error unless `scripts/require-stand-in.sh` says that real Ignav calls are off (NFR17.2). That file only
 * defines functions, so running it proves nothing: it is loaded, its function is called, and its PASS line must be
 * there too, because a command that did nothing also ends with 0.
 *
 * `mainFolder` is the repository. It is a parameter for the test of this check only; no setting can change it.
 */
export function requireStandIn(mainFolder: string): void {
  const result = spawnSync(bash(), ['-c', '. scripts/require-stand-in.sh && require_stand_in'], {
    cwd: mainFolder,
    // These two could send the check to another Compose file, or run something before it.
    env: { ...process.env, STAND_IN_COMPOSE_FILE: undefined, BASH_ENV: undefined },
    encoding: 'utf8',
    timeout: TIME_LIMIT_MS,
  });
  const lines = (result.stdout ?? '').split(/\r?\n/);
  if (!result.error && result.status === 0 && lines.includes(CALLS_ARE_OFF)) {
    return;
  }
  const reason = result.error
    ? `the check did not run or did not end in ${TIME_LIMIT_MS / 1000} s: ${result.error.message}`
    : `the check ended with ${result.status} and did not say "${CALLS_ARE_OFF}"`;
  throw new Error(
    `The browser tests stop before the first page: ${reason}.\n${result.stderr ?? ''}`.trimEnd(),
  );
}

/** On Windows the first `bash` can be the one of WSL, which does not see the same Docker and folders. */
function bash(): string {
  if (process.platform !== 'win32') {
    return 'bash';
  }
  const found = spawnSync('where.exe', ['git'], { encoding: 'utf8', timeout: TIME_LIMIT_MS });
  const gits = (found.stdout ?? '').split(/\r?\n/).filter((line) => line !== '');
  const candidates = gits.flatMap((git) =>
    ['..', '../..', '../../..'].map((up) => join(dirname(git), up, 'bin', 'bash.exe')),
  );
  const gitBash = candidates.find(existsSync);
  if (!gitBash) {
    throw new Error('The browser tests need Git Bash, which comes with Git for Windows.');
  }
  return gitBash;
}
