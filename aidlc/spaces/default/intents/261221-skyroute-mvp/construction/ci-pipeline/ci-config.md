# CI Configuration - phase 0

CI tool: GitHub Actions. Every workflow file is in `.github/workflows/`; permissions are read-only (`contents: read`), matching the repository default. Actions are pinned by major version and kept current by Dependabot.

## Workflows

| Workflow | Trigger | Jobs (check name) | What it runs |
| --- | --- | --- | --- |
| `ci-api-gateway.yml` | every pull request to `main` and push to `main` | `changes`, `build, test, scan`, `gateway-result` | Spotless check; `mvnw verify` (unit, integration, ArchUnit, OpenAPI contract tests, JaCoCo floors 70% service and 80% domain); image build; Trivy (critical with a fix fails) |
| `ci-search-service.yml` | same | `changes`, `build, test, scan`, `search-result` | same, for `services/search-service` |
| `ci-provider-ignav.yml` | same | `changes`, `build, test, scan`, `ignav-result` | same, for `providers/provider-ignav` |
| `ci-frontend.yml` | same | `changes`, `lint, test, build, accessibility, scan`, `frontend-result` | ESLint, Prettier, Vitest with coverage, production build, axe on the built page in Chrome, image build, Trivy |
| `secret-scan.yml` | every pull request; push to `main` | `secret-scan` | gitleaks over the whole repository |
| `sonar.yml` | every pull request to `main`; push to `main` | `sonarcloud` | Runs the three services' `mvnw verify` and the frontend coverage run, then one SonarCloud analysis of the repository with every JaCoCo report and the frontend lcov; waits for the quality gate |
| `e2e.yml` | pull requests to `main` | `changes`, `verify walking skeleton`, `e2e-result` | Builds the images and runs `scripts/verify.sh` against the Compose stack; Playwright joins in phase 1 |
| `image-scan.yml` | weekly (Monday 06:00 UTC) and manual | `scan <image>` | Trivy report on the pinned third-party images; report only |

Path filters live in each workflow's `changes` job, not in the trigger, so the `*-result` check always reports and can be required: a pull request that does not touch a service gets a passing result without running its build.

`sonar.yml` replaced the per-service SonarCloud steps (owner's decision "One repo project", 2026-12-21). It runs on every pull request because one SonarCloud analysis replaces the previous results for the whole project, so it must always see every module. Settings are in `sonar-project.properties`: project code only, with `.claude/`, `aidlc/` and `docs/` excluded.

## Secrets and variables

| Name | Kind | Value | Used by |
| --- | --- | --- | --- |
| `SONAR_TOKEN` | secret | set by the owner | `sonar.yml` |
| `SONAR_ORGANIZATION` | variable | `hsananto` (proposed default, confirmed with the summary) | `sonar.yml` |
| `SONAR_PROJECT_KEY` | variable | `HsanAnto_SkyRoute` (same) | `sonar.yml` |
| `LOCALSTACK_AUTH_TOKEN` | secret | added in phase 3 | `e2e.yml` from phase 3 |

Without the two variables or the token, `sonar.yml` passes with a notice and analyses nothing, so the variables must be set before the first pull request for the `sonarcloud` check to mean anything.

## Artifacts

None are published in this intent. CI builds images only to scan them. ECR, version tags `vX.Y.Z` and `deploy.yml` with GitHub OIDC arrive in phase 5.

## Branches and merges

`main` is protected by a ruleset: pull request required, linear history, no force push, no deletion. Pull requests are squash-merged with the pull request title as the commit message, so titles follow Conventional Commits. Head branches are deleted after merge.

## Changes made in this stage

- Removed the SonarCloud steps and their variables from `ci-api-gateway.yml`, `ci-search-service.yml` and `ci-provider-ignav.yml`, and renamed their build job to `build, test, scan`.
- Added `sonar.yml` and `sonar-project.properties`, with the quality gate wait.
- Updated `docs/08-infrastructure.md` (workflow table, required checks, SonarCloud settings).
