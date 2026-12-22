import { expect, test } from '@playwright/test';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { delimiter, dirname, join } from 'node:path';
import { requireStandIn } from '../support/mode-check';

const FRONTEND = join(__dirname, '..', '..');

/** A command "docker" that answers with invented settings, so no container is needed and none is touched. */
function falseDocker(folder: string, setting: string): void {
  mkdirSync(folder, { recursive: true });
  const script = `#!/bin/sh
case " $* " in
  *" config "*) ${setting ? `printf '      IGNAV_REAL_API: %s\\n' '${setting}'` : 'exit 1'} ;;
  *" ps "*) exit 0 ;;
  *) exit 1 ;;
esac
`;
  writeFileSync(join(folder, 'docker'), script, { mode: 0o755 });
}

/** Starts Playwright with its real settings and this folder first in the path. */
function startPlaywright(folder: string, file: string) {
  const pathName = Object.keys(process.env).find((name) => name.toUpperCase() === 'PATH') ?? 'PATH';
  return spawnSync(
    process.execPath,
    [
      join(FRONTEND, 'node_modules', '@playwright', 'test', 'cli.js'),
      'test',
      '--project=start-check',
      '--reporter=line',
      `--output=${join(dirname(file), 'inner-results')}`,
    ],
    {
      cwd: FRONTEND,
      env: {
        ...process.env,
        [pathName]: `${folder}${delimiter}${process.env[pathName] ?? ''}`,
        START_CHECK_FILE: file,
        IGNAV_REAL_API: undefined,
      },
      encoding: 'utf8',
      timeout: 50_000,
    },
  );
}

for (const { mode, setting, reached, reason } of [
  { mode: 'off', setting: 'false', reached: true, reason: '' },
  { mode: 'on', setting: 'true', reached: false, reason: 'IGNAV_REAL_API is not exactly false' },
  { mode: 'unreadable', setting: '', reached: false, reason: 'do not say whether real Ignav' },
]) {
  test(`with real calls ${mode} the first test is ${reached ? '' : 'not '}reached`, () => {
    const testInfo = test.info();
    const folder = testInfo.outputPath('false-docker');
    const file = testInfo.outputPath('reached.txt');
    falseDocker(folder, setting);

    const result = startPlaywright(folder, file);

    const output = `${result.stdout}${result.stderr}`;
    expect(existsSync(file), output).toBe(reached);
    expect(result.status, output).toBe(reached ? 0 : 1);
    if (!reached) {
      expect(output).toContain('The browser tests stop before the first page');
      expect(output).toContain(reason);
    }
  });
}

test('a script that prints nothing does not pass for "off"', () => {
  const testInfo = test.info();
  const mainFolder = testInfo.outputPath('main-folder');
  mkdirSync(join(mainFolder, 'scripts'), { recursive: true });
  // The function is there and ends with 0, but it checks nothing and says nothing.
  writeFileSync(join(mainFolder, 'scripts', 'require-stand-in.sh'), 'require_stand_in() { :; }\n');

  expect(() => requireStandIn(mainFolder)).toThrow(/ended with 0 and did not say/);
});

test('an empty script does not pass for "off"', () => {
  const testInfo = test.info();
  const mainFolder = testInfo.outputPath('main-folder');
  mkdirSync(join(mainFolder, 'scripts'), { recursive: true });
  writeFileSync(join(mainFolder, 'scripts', 'require-stand-in.sh'), '');

  expect(() => requireStandIn(mainFolder)).toThrow(/stop before the first page/);
});
