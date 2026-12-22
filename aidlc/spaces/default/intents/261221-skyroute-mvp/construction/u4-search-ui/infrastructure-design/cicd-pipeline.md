# CI/CD Pipeline - u4-search-ui

Inputs: `construction/u4-search-ui/nfr-design/performance-design.md` (budgets), `security-design.md` (checks, "Tests never leave the machine"), `logical-components.md`, `infrastructure-specification.md`, `infrastructure-design-questions.md`, the workflows in `.github/workflows/`, `scripts/`, team Deployment, Testing Posture and Way of Working practices.

The workflows, their result checks and their gates stay. Steps are added inside two of them.

## Changes

| File | Change |
| --- | --- |
| `.github/workflows/ci-frontend.yml` | Three new checks, see below. The axe step stays and now sees the search page |
| `.github/workflows/e2e.yml` | Node, browsers, the test of the mode check, and Playwright after `verify.sh`; its reports are kept on failure |
| `.github/workflows/sonar.yml` | Fails when a SonarCloud setting is missing (already done on this branch) |
| `sonar-project.properties` | `frontend/e2e` in `sonar.tests` and in `sonar.test.inclusions`, so it counts as tests and not as code without coverage |
| `scripts/verify.sh` | One new step: no typed airport text in the traces |
| `frontend/scripts/check-index.mjs` | New: the check of the built `index.html` |
| `frontend/scripts/check-container.sh` | New: the check of the finished container |
| `frontend/e2e/`, `frontend/playwright.config.ts` | New: the browser tests |
| `frontend/vitest.config.ts` | The coverage limits, which do not exist today: 70% overall, 80% for search rules, address and formats |
| `frontend/angular.json` | Size limits, styles no longer copied into `index.html` |
| `frontend/package.json`, `package-lock.json` | Playwright, axe for Playwright and the font; the commands `e2e` and `e2e:check-start`; Prettier also on `e2e/` |
| `frontend/eslint.config.js` | The prefix `sr` beside `app`; no `innerHTML` and no `bypassSecurityTrust...`; `e2e/` included |
| `frontend/tsconfig.e2e.json` | New: types of the browser tests, checked in `ci-frontend.yml` |
| `frontend/.dockerignore`, `.gitignore` | Tests, reports and recordings left out |

`ci-api-gateway.yml` runs because its service changes, with no edit. Dependabot already covers the new npm packages.

## Stages for a pull request

| Stage | What runs | Gate |
| --- | --- | --- |
| Lint and formatting | ESLint and Prettier, also on `e2e/`; Spotless in the gateway | Blocks |
| Tests | Vitest with Angular Testing Library; the gateway's tests, with the new one for its traces | Blocks |
| Coverage | Vitest: 70% overall, 80% for search rules, address and formats. JaCoCo in the gateway, as today | Blocks |
| Packages | **New**: Trivy on `package-lock.json`, critical findings with a fix, development packages left out | Blocks |
| Build | Production build with its size limits. **New**: no script, handler or `javascript:` address written inside `index.html` | Blocks |
| Accessibility | axe on the search page as it opens | Blocks |
| Image | Build, **new** container check, then Trivy on critical findings with a fix | Blocks |
| Static analysis | SonarCloud, through `sonar.yml` | Blocks when a setting is missing, otherwise as configured today |
| Secrets | gitleaks | Blocks |
| End to end | The script tests, `verify.sh`, then Playwright | Blocks |

## Container check

`check-container.sh` starts the image it is given, on a free port of `127.0.0.1`, and removes only the containers it started. It needs no other container and takes a few seconds.

| Case | Expected |
| --- | --- |
| Default addresses | `/`, `/results?from=BOG`, a script, `config.json` and a missing script each have the four security headers, once |
| Content policy | Holds the two origins, without their paths |
| Other valid addresses | `config.json` and the policy both show them |
| Compression | A script and the style file arrive compressed; the font does not |
| Cache | Every script, style and font of the build: exactly one year. `/`, `/index.html`, `/results` and `favicon.ico`: exactly `no-cache`. `config.json`: exactly `no-store`. An absent header fails |
| Missing script, style, font and image, with and without a hash in the name | `404`, with `no-store` |
| Each refused address of NFR9.3 | The container ends with an error that names the setting and does not print the value |

## Browser tests in `e2e.yml`

Order inside the existing job:

1. As today: build the images, pull the others, test the scripts.
2. Install Node and the npm packages, then download Chromium and Firefox. The browsers are cached by Playwright version, and the download uses `retry-download.sh`. A download that fails three times fails the job.
3. **New**: `npm run e2e:check-start`, the test of the mode check of Playwright, before the stack starts. It uses a false `docker` and the real Playwright settings with one small project, `start-check`. Its only test opens no page: it writes a file. The file must exist when the mode is off, and must not exist in every other case. The normal run leaves this project out.
4. `verify.sh`, which leaves the whole stack running, with the adapter started again.
5. **New**: `npm run e2e`.
6. Logs, reports and tear down, as today.

| Setting | Value | Reason |
| --- | --- | --- |
| Browsers | Chromium and Firefox run every flow | NFR12.1 |
| Repeats after a failure | 0 | An unstable test must be fixed, not hidden |
| Tests at the same time | 2 | The runner also runs the stack |
| Measurements | Chromium only, one at a time, after all other tests | Other tests would slow them |
| One test | 30 s | Longer than the 10 s limit of a call |
| Whole Playwright run | 6 minutes | Keeps the job inside its 20 minutes |
| Address opened | `http://localhost:4200`, never `127.0.0.1` | The gateway and the Collector accept calls from `localhost` only |
| Allowed addresses | The frontend, and the two in its `config.json` | Works with another `GATEWAY_PORT` |
| Browser console | Any error or page exception fails the test (NFR15.3). One kind is let through: the browser's own "failed to load" line for an address where that test itself gave the failing answer | Failure cases always write that line |
| Kept on failure | Report, screenshots and recording, 7 days, with the Compose logs | Simulated data only, no key |
| Skipped tests | A test marked `only` fails the run in CI | No part can be left out by mistake |

The Playwright spike measures how long steps 2, 3 and 5 take. If the job would pass 17 minutes, the owner is asked before anything is split or left out.

The tests stop no container. The cases with the API not reachable, a slow answer or an exhausted allowance are answered by Playwright in place of the gateway, so the stack stays whole for the other tests. Those answers are checked against the contract.

## Step in `verify.sh`

After the trace of the search:

1. Ask the gateway for `airports?query=zzmarker` with a new correlation ID. Expect `200` and no airports.
2. Ask Jaeger for the trace of that ID, every 2 s, at most 30 s, until it has spans of `api-gateway` and `search-service`, at least two server spans and at least one client span. Airports use no Redis, so the client span is the one of the gateway.
3. Fail when they do not all arrive, or when `zzmarker` is anywhere in the trace.

It adds a few seconds.

## On the laptop

With the stack running, from `frontend/`: `npx playwright install chromium firefox` once, then `npm run e2e`. The same start check applies, so it stops when real Ignav calls are on. On Windows it needs Git Bash, which comes with Git.

## Deployment, promotion and rollback

- Nothing is deployed in this intent. The Unit is done when its checks pass and the phase demo runs on the local stack with the stand-in.
- One environment, so no promotion. Images are built in each run and not published.
- Rollback: see "Undoing the change" in `infrastructure-specification.md`, then run `verify.sh` of the earlier version.

## Secrets

This Unit adds none. `IGNAV_API_KEY` is never in GitHub, and `SONAR_TOKEN` stays the only repository secret. The browser tests never read `.env`: the mode check reads only the value of the switch.
