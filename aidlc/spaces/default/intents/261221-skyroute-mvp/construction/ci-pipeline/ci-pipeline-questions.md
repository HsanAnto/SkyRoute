# CI Pipeline Questions - phases 0 and 1

The questions were answered in phase 0 (2026-12-21). Phase 1 raised no new one: the summary below was confirmed again when phase 1 was closed.

Already settled, not asked again:
- CI tool: GitHub Actions (`docs/08-infrastructure.md`, team.md Deployment).
- Branch strategy: short-lived `feat/`, `fix/`, `docs/`, `chore/` branches, squash-merged into a protected `main` through pull requests (team.md Way of Working; repository ruleset).
- Gates before merge: every test level runs in CI and a failing check blocks the pull request; coverage floors and quality targets are never lowered (team.md Testing Posture).
- Artifact repositories: none in this intent. CI builds images only to scan them; ECR and `deploy.yml` arrive in phase 5 (team.md Deployment).
- SonarCloud: one project for the repository, analysed by `sonar.yml`, excluding `.claude/`, `aidlc/` and `docs/` (owner's answer "One repo project", 2026-12-21).

## Q1. [Pipeline] SonarCloud organization and project key (repository variables `SONAR_ORGANIZATION` and `SONAR_PROJECT_KEY`)

A. Organization `hsananto`, project key `HsanAnto_SkyRoute` (SonarCloud's defaults for a project imported from the GitHub account HsanAnto; check them under the project's Information page)
X. Other (please specify)

[Answer]: A (proposed as the default; the owner confirms it with the summary below or names the real keys)

## Q2. [Pipeline] Does a failed SonarCloud quality gate block the pull request?

A. Yes: the analysis waits for the quality gate and the `sonarcloud` check fails when the gate fails (team.md: "SonarCloud in CI, with no blocking issues")
B. No: report only; the check fails only when the analysis itself cannot run
X. Other (please specify)

[Answer]: A

## Q3. [Pipeline] Which checks to require on `main` after the first pull request runs them

A. All seven: `gateway-result`, `search-result`, `ignav-result`, `frontend-result`, `e2e-result`, `secret-scan` and `sonarcloud`
B. The same without `sonarcloud`, so a SonarCloud outage never blocks a merge
X. Other (please specify)

[Answer]: A

## Consolidated Summary Confirmation

- SonarCloud keys: organization `hsananto`, project key `HsanAnto_SkyRoute`, set as the repository variables `SONAR_ORGANIZATION` and `SONAR_PROJECT_KEY` (Q1). The analysis runs; when a setting is missing, the check fails on a pull request from this repository.
- A failed SonarCloud quality gate fails the `sonarcloud` check and blocks the pull request; the analysis waits for the gate (Q2).
- Required checks on `main`, all seven active in the ruleset: `gateway-result`, `search-result`, `ignav-result`, `frontend-result`, `e2e-result`, `secret-scan`, `sonarcloud` (Q3).
- Unchanged and already settled: GitHub Actions; squash-merged pull requests into a protected `main`; every test level runs before merge, the browser tests included since phase 1; no artifact repository until phase 5.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
