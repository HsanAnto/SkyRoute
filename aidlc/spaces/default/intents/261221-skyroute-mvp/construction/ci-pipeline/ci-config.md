# CI Configuration - phase 1

Describes the CI on `main` at `ca48650` (2026-12-22), at the close of phase 1. The workflow files are the source of truth; `docs/08-infrastructure.md` has the summary for readers of the project.

CI tool: GitHub Actions. Every workflow file is in `.github/workflows/`; permissions are read-only (`contents: read`), matching the repository default. Actions are pinned by version and kept current by Dependabot.

## Workflows

| Workflow | Trigger | Jobs (check name) | What it runs |
| --- | --- | --- | --- |
| `ci-api-gateway.yml` | every pull request to `main` and push to `main` | `changes`, `build, test, scan`, `gateway-result` | Spotless check; `mvnw verify` (unit, integration, ArchUnit, OpenAPI contract tests, JaCoCo floors 70% service and 80% domain); image build from the tested jar; Trivy (critical with a fix fails) |
| `ci-search-service.yml` | same | `changes`, `build, test, scan`, `search-result` | same, for `services/search-service`; also when the exchange rates or the Compose file change, because its tests read them |
| `ci-provider-ignav.yml` | same | `changes`, `build, test, scan`, `ignav-result` | same, for `providers/provider-ignav`; also when the stand-in's answers change |
| `ci-frontend.yml` | same | `changes`, `lint, test, build, accessibility, scan`, `frontend-result` | Trivy on the npm packages the app ships; ESLint; Prettier; types of the browser tests; Vitest with coverage; production build; no script inside the built page; axe on the built search page; image build; check of the finished container (headers, compression, cache rules, refused addresses); Trivy on the image |
| `secret-scan.yml` | every pull request; push to `main` | `secret-scan` | gitleaks over the whole repository |
| `sonar.yml` | every pull request to `main`; push to `main` | `sonarcloud` | `mvnw verify` of the three services and the frontend coverage run, then one SonarCloud analysis of the repository; waits for the quality gate |
| `e2e.yml` | pull requests to `main` | `changes`, `verify the stack and test in the browser`, `e2e-result` | Tests of the download retry and of the check that stops when real Ignav calls are on; builds the images; `scripts/verify.sh` on the Compose stack; Playwright in Chromium and Firefox on the same stack |
| `image-scan.yml` | weekly (Monday 06:00 UTC) and manual | `list images`, `scan <image>` | Trivy report on every third-party image of the Compose file; report only |

Path filters live in each workflow's `changes` job, not in the trigger, so the `*-result` check always reports and can be required: a pull request that does not touch a service gets a passing result without running its build.

One SonarCloud analysis replaces the previous results for the whole project, so `sonar.yml` runs on every pull request and always sees every module. Settings are in `sonar-project.properties`: project code only, with `.claude/`, `aidlc/` and `docs/` excluded.

Run times on pull request 22, which touched every module: 2.1 to 4.1 minutes for each service and the frontend, 5.7 for SonarCloud and 5.2 for the end-to-end check. They run at the same time.

## Downloads

- `ci-<service>.yml` caches Maven and the libraries of its service. `e2e.yml` reads the same caches through `.github/e2e-build.yml` and still builds every image with its Dockerfile, as `docker compose up` does.
- `scripts/retry-download.sh` repeats a failed download up to 3 times (Maven itself, image builds, browsers). It is never used for tests.
- `e2e.yml` caches the Playwright browsers by version.

## Secrets and variables

| Name | Kind | Value | Used by |
| --- | --- | --- | --- |
| `SONAR_TOKEN` | secret | set by the owner | `sonar.yml` |
| `SONAR_ORGANIZATION` | variable | `hsananto` | `sonar.yml` |
| `SONAR_PROJECT_KEY` | variable | `HsanAnto_SkyRoute` | `sonar.yml` |
| `LOCALSTACK_AUTH_TOKEN` | secret | added in phase 3 | `e2e.yml` from phase 3 |

All three SonarCloud settings are in place. When one is missing, the `sonarcloud` check fails on a pull request from this repository; on a pull request from a fork and on a push to `main` the analysis is skipped with a notice. Dependabot reads its own copy of the secrets, the Dependabot secrets of the repository.

CI has no Ignav key and needs none: every test uses the stand-in.

## Artifacts

No image or package is published in this intent. CI builds images only to test and scan them. `e2e.yml` keeps the Compose logs, and the browser reports of a failed run, for 7 days. ECR, version tags `vX.Y.Z` and `deploy.yml` with GitHub OIDC arrive in phase 5.

## Branches and merges

`main` is protected by a ruleset: pull request required, seven required checks, linear history, no force push, no deletion. Pull requests are squash-merged with the pull request title as the commit message, so titles follow Conventional Commits. The ruleset also allows a rebase merge; squash is the team's rule.

## Changes since phase 0

- `sonar.yml` fails instead of passing silently when its settings are missing (U4). Before that, a misspelled variable had skipped the analysis without anyone noticing.
- `e2e.yml` runs the Playwright tests (U4).
- `ci-frontend.yml` checks the shipped packages, the built page and the finished container (U4).
- Maven downloads are cached and retried (pull request 19).
- `image-scan.yml` reads its list of images from the Compose file, and Dependabot groups its updates by month (pull request 16).
