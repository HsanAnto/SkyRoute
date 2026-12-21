# Build and Test Summary - phase 0 (u1-walking-skeleton)

Single Build and Test pass for the phase 0 close, over the only Unit built so far. The full Build and Test runs again once every Unit is built.

## Build status

Build succeeded: three Spring Boot services (format check, tests, coverage floors), the Angular frontend (lint, format, tests, build) and four images. Prerequisites and commands: `build-instructions.md`.

## Test types

| Type | Where | Instructions |
| --- | --- | --- |
| Unit (domain, test-first) | JUnit 5, AssertJ; Vitest | `u1-walking-skeleton/code-generation/unit-test-instructions.md` |
| Integration (HTTP boundaries with WireMock, contracts, ArchUnit) | Spring Boot Test | `integration-test-instructions.md` |
| Whole stack (cold start, trace, failure path) | `scripts/verify.sh` | `integration-test-instructions.md` |
| Latency | `scripts/measure-search.sh` | `integration-test-instructions.md` |
| Image scan, accessibility, secret scan, static analysis | Trivy, axe, gitleaks, SonarCloud | run locally where possible; all run in CI |

Performance and security instruction files are not generated: the strategy is Standard.

## Coverage expectations

Per service: at least 70% line coverage overall and 80% of the domain package (team floors), plus the mvp scope floor of 80% on the assembled project. Frontend: reported, no affirmed floor.

## Target Verification Matrix

| Target ID | Source | Expected | Actual | Evidence | Owning Stage | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| NFR12.1-gw | nfr-requirements/reliability-requirements.md NFR12.1 | api-gateway service >= 70%, domain >= 80% | 95.1%, 95.2% | test-results.md Coverage | build-and-test | Met |
| NFR12.1-search | same | search-service >= 70%, >= 80% | 93.4%, 82.9% | test-results.md Coverage | build-and-test | Met |
| NFR12.1-ignav | same | provider-ignav >= 70%, >= 80% | 95.6%, 100% | test-results.md Coverage | build-and-test | Met |
| SCOPE-MVP-COV | org.md Testing Posture (mvp) | 80% line coverage, assembled project | Java 94.6%, frontend 90.7% | test-results.md Coverage | build-and-test | Met |
| TC-TESTS-PASS | code-generation-plan.md Testing Contract | every test passes | 126/126 | test-results.md Tests | build-and-test | Met |
| TC-CI-BEFORE-MERGE | code-generation-plan.md Testing Contract; team.md | selected tests run in CI before merge | - | - | ci-pipeline | N/A (CI Pipeline, later in this plan, sets up CI to run these tests before merge) |
| NFR13.1 | performance-requirements.md | core healthy within 180 s | 21 s | test-results.md Cold start, run 2 | build-and-test | Met |
| NFR13.2 | performance-requirements.md | apps healthy within 5 min | 28 s (both runs) | test-results.md Cold start | build-and-test | Met |
| NFR13.3 | reliability-requirements.md | health checks; ordered start | all containers healthy in order | verify.sh run 2 | build-and-test | Met |
| NFR13.4 | reliability-requirements.md | unhealthy container named, others keep running | named the leftover containers | verify.sh run 3 earlier on 2026-12-21 (code-summary deviation 14) | build-and-test | Met |
| NFR13.5 | reliability-requirements.md | adapter down gives 503 with the ID | 503 `no-provider-available`, ID echoed | verify.sh run 2; SearchControllerIntegrationTest | build-and-test | Met |
| NFR13.6 | reliability-requirements.md | search stub unreachable gives a Problem 503 within 4 s | 503 `service-unavailable` | GatewayUnreachableIntegrationTest | build-and-test | Met |
| NFR13.7 | reliability-requirements.md | browser gives up after 10 s | tested | api-client.spec.ts (jsdom) | build-and-test | Met |
| NFR13.8 | reliability-requirements.md | missing configuration stops start-up naming the key | exit 1 naming `skyroute.search.ignav.baseUrl` | test-results.md Other checks | build-and-test | Met |
| NFR16.1 | performance-requirements.md | stub search p95 under 1 s | p95 24 ms | measure-search.sh | build-and-test | Met |
| NFR16.2 | performance-requirements.md | 3 s adapter budget, then 503 | tested with a WireMock delay | IgnavProviderClientTest | build-and-test | Met |
| NFR16.3 | scalability-requirements.md | one instance per service | one each | docker-compose.yml | build-and-test | Met |
| NFR16.4 | scalability-requirements.md | fits 16 GB; heaps 384 MB; Jaeger 512 MB | limits 4,736 MB; peak use about 1.7 GB | verify.sh memory check and memory table | build-and-test | Met |
| NFR16.5 | scalability-requirements.md | stateless services | no state held | code review; SearchUseCase | build-and-test | Met |
| NFR17.1 | scalability-requirements.md | zero spend | WireMock only, no cloud | docker-compose.yml | build-and-test | Met |
| NFR11.1 | observability-requirements.md | UUID kept and lowercased, others replaced | tested; uppercase sample echoed lowercase | CorrelationIdTest; gateway spike | build-and-test | Met |
| NFR11.2 | observability-requirements.md | invalid `traceparent` starts a new trace | tested | GatewayRoutingIntegrationTest | build-and-test | Met |
| NFR11.3 | observability-requirements.md | Collector or Jaeger loss never fails a request | tested; Maven tests pass with export failing | telemetry.service.spec.ts; test-results.md | build-and-test | Met |
| NFR11.4 to NFR11.7 | observability-requirements.md | 100% sampling, one trace end to end, Jaeger in memory 10,000 traces, Collector in the profile | trace found with all three services after 4 s; frontend span is the root | verify.sh run 2; OTel spike | build-and-test | Met |
| NFR11.8 | observability-requirements.md | JSON log lines with correlation and trace IDs | ECS JSON lines observed | Maven test output | build-and-test | Met |
| NFR11.9, NFR11.10 | observability-requirements.md | health and metrics endpoints, per-route metrics | health used by Compose; Prometheus scrapes | verify.sh | build-and-test | Met |
| NFR9.1 | security-requirements.md | no secret or `.env` committed | none staged | test-results.md Other checks | build-and-test | Met |
| NFR9.2 | security-requirements.md | a found secret blocks the merge | - | `secret-scan.yml` on the first pull request | ci-pipeline | N/A (CI Pipeline, later in this plan, sets up CI to run these tests before merge) |
| NFR9.3 | security-requirements.md | adapter starts without a key | runs with no key set | verify.sh | build-and-test | Met |
| NFR9.4 to NFR9.8 | security-requirements.md | CORS rules on the gateway and the Collector | tested; Collector preflight checked | GatewayRoutingIntegrationTest; OTel spike | build-and-test | Met |
| NFR10.1 | security-requirements.md | no critical finding in images | 0 CRITICAL in 4 images | test-results.md Other checks | build-and-test | Met |
| NFR10.2 | security-requirements.md | images pinned, never `latest` | all pinned | Dockerfiles, docker-compose.yml | build-and-test | Met |
| NFR12.2 | reliability-requirements.md | no blocking static-analysis issue | - | `sonar.yml` on the first pull request | ci-pipeline | N/A (CI Pipeline, later in this plan, sets up CI to run these tests before merge) |
| NFR14.1 | reliability-requirements.md | axe: no serious or critical violation in a real browser | not run here (no ChromeDriver) | `ci-frontend.yml` on the first pull request | ci-pipeline | Unverified (browser check: no real browser engine ran it here) |
| NFR15.1, NFR15.2 | security-requirements.md | no personal data in logs or spans | none: span attributes limited, no bodies logged | verify.sh trace; log output | build-and-test | Met |

## Readiness

- Build-ready: yes.
- Test-ready: yes; every local test and check passed.
- Deployment-ready: "deployed" in this intent means the local Compose demo, which passes. The GitHub checks (secret scan, SonarCloud, axe, CI per service) run on the first pull request.

## Known limitations

- Accessibility was not checked in a real browser on this machine; `ci-frontend.yml` does it on GitHub.
- SonarCloud needs the `SONAR_PROJECT_KEY` and `SONAR_ORGANIZATION` repository variables; without them `sonar.yml` skips with a notice.
- Open review minors carried to phase 1: the gateway route `/api/v1/**` is wider than the design's `/api/v1/searches`; the gateway's connect and response timeouts add up to about 5 s instead of 4 s (504 seen after 4.27 s in the gateway spike); OTLP export errors are logged when the `apps` profile runs without `observability`.
- HIGH image findings with a fix (OS packages in the Ubuntu and Alpine base images) are not blocking; Dependabot proposes base-image updates.
