# Infrastructure Design - u1-walking-skeleton - Questions

Inputs read: `construction/u1-walking-skeleton/nfr-design/` (all six designs), `inception/domain-design/components.md`, `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md`, team Deployment and Testing Posture practices, `docs/08-infrastructure.md`.

Already settled and not asked again: local only on Docker Compose in `infra/docker-compose/` with `core` (default), `apps` and `observability` profiles; no cloud resource in this intent; per-container memory limits; GitHub Actions with `ci-<service>.yml` path filters, `ci-frontend.yml` and `e2e.yml`; gitleaks, Trivy, Dependabot, SonarCloud when its project exists; rollback by reverting the squash commit.

The NFR Design review (READY) raised two Major points that are decided here: the timeouts do not nest as claimed (Q1), and the gateway's own timeout answer is not designed (Q2).

## Q1. [Platform] Timeout values so each inner timeout fires first

A. Total-time timeouts (connect included): adapter to WireMock 2 s, stub to adapter 3 s, gateway to stub 4 s, browser 10 s. The 3 s stub budget is tested in the stub's own integration test with WireMock standing in for the adapter and a 3.5 s delay; the adapter's 2 s is tested in the adapter's test
B. Same values, but connect and read set separately (connect 500 ms everywhere, read as above minus 500 ms)
X. Other (please specify)

[Answer]: A. Total-time timeouts (connect included): adapter to WireMock 2 s, stub to adapter 3 s, gateway to stub 4 s, browser 10 s. The 3 s stub budget is tested in the stub's own integration test with WireMock standing in for the adapter and a 3.5 s delay; the adapter's 2 s is tested in the adapter's test

## Q2. [Platform] What the gateway answers when the search stub times out or is unreachable

A. A gateway error handler maps timeout and connection errors to `503` Problem Details (`/problems/service-unavailable`) carrying `X-Correlation-Id`, with the CORS headers applied to error answers too, so S0 can read the ID
B. Keep the gateway default (`504`, plain body); the frontend treats any non-200 the same way and shows the ID it generated
X. Other (please specify)

[Answer]: X. Option 1 (Problem Details with X-Correlation-Id and CORS headers), but use 504 when the stub times out and 503 when it cannot be reached.

## Q3. [Platform] End-to-end check in CI during phase 0

A. `e2e.yml` exists from phase 0 and runs `scripts/verify.sh` (stack up, one search through the gateway, trace found in Jaeger by correlation ID, memory sum check) on pull requests to `main` that touch services, frontend or `infra/`; Playwright joins in phase 1
B. `e2e.yml` waits for phase 1; in phase 0 `scripts/verify.sh` runs only locally
X. Other (please specify)

[Answer]: A. `e2e.yml` exists from phase 0 and runs `scripts/verify.sh` (stack up, one search through the gateway, trace found in Jaeger by correlation ID, memory sum check) on pull requests to `main` that touch services, frontend or `infra/`; Playwright joins in phase 1

## Ambiguity check

- Q2 problem types: the contract table has no type for a gateway timeout or an unreachable service. Two gateway-owned types are added: `/problems/upstream-timeout` (504) when the stub does not answer within 4 s, and `/problems/service-unavailable` (503) when the stub cannot be reached (connection refused or no healthy instance). Both carry `X-Correlation-Id` and the CORS headers. This refines NFR13.6, which said 503 for both; both types go on the documentation update list for `docs/04` and the C1/C8 problem table. The frontend already treats any non-200 the same way, so S0 is unaffected.
- Q3 runner budget: the GitHub-hosted runner has about 16 GB of memory, so the 5.5 GB stack fits; the job builds the three service images and the frontend, starts every profile, and has a 20-minute timeout.

## Consolidated Summary Confirmation

- Deployment: local only, Docker Compose in `infra/docker-compose/`, profiles `core` (default), `apps`, `observability`; one bridge network; published ports bound to 127.0.0.1; per-container memory limits summing to 5,504 MB; no cloud resource.
- Timeouts (Q1): total-time, connect included: adapter to WireMock 2 s, stub to adapter 3 s, gateway to stub 4 s, browser 10 s; each tested in its own component's test.
- Gateway errors (Q2): `504 /problems/upstream-timeout` when the stub times out, `503 /problems/service-unavailable` when it cannot be reached; both Problem Details with `X-Correlation-Id` and CORS headers.
- Monitoring: Collector, Jaeger (in memory, 10,000 traces), Prometheus (15 s scrape), one provisioned Grafana dashboard; no alerting.
- CI/CD (Q3): `ci-api-gateway.yml`, `ci-search-service.yml`, `ci-provider-ignav.yml`, `ci-frontend.yml` with path filters; `e2e.yml` runs `scripts/verify.sh` on pull requests to `main` from phase 0, Playwright from phase 1; gitleaks, Trivy, Dependabot, SonarCloud when its project exists; no deployment, rollback by reverting the squash commit.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
