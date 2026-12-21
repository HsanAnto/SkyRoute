# Tech Stack Decisions - u1-walking-skeleton

Inputs: project Tech Stack and ADR 0005 (`aidlc/spaces/default/memory/project.md`), `docs/08-infrastructure.md`, `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `nfr-requirements-questions.md`. Every choice below is inside the affirmed Tech Stack; none needs a new ADR.

| Area | Choice | Why |
| --- | --- | --- |
| Backend language and runtime | Java 25 (LTS), Spring Boot 4, Maven Wrapper per service | Tech Stack |
| Gateway | Spring Cloud Gateway with a correlation filter and CORS configuration | Tech Stack; BR2.2, BR3.5 |
| HTTP client from search stub to adapter | Spring's HTTP client with a 3 s timeout | C2 budget, BR3.4 |
| Architecture checks | ArchUnit | BR1.5 |
| Formatting | Palantir Java Format under Spotless | Team Code Style |
| Coverage | JaCoCo with 80% domain and 70% overall floors | BR4.3, NFR12 |
| Tests | JUnit 5, Mockito, AssertJ, Spring Boot Test, Testcontainers, WireMock | Team Testing Posture |
| Logs | Structured JSON logging built into Spring Boot | BR1.6 |
| Tracing and metrics in services | Micrometer with the OpenTelemetry bridge, OTLP export to the Collector | Tech Stack; BR2.5 |
| Tracing in the browser | OpenTelemetry web SDK (fetch instrumentation, OTLP over HTTP) | Q1 of Functional Design; part of OpenTelemetry in the Tech Stack |
| Span pipeline | OpenTelemetry Collector, then Jaeger (in memory, 10,000 traces) | Q1 and Q2; part of OpenTelemetry in the Tech Stack; recorded for the `docs/08` update |
| Metrics and dashboards | Prometheus and Grafana | Tech Stack |
| Frontend | Angular (latest stable), standalone components, signals, Angular Material 3 | Tech Stack; team Code Style |
| Frontend tests and checks | Vitest with Angular Testing Library, axe, ESLint, Prettier, Playwright | Team Testing Posture |
| Provider stand-in | WireMock container with recorded Ignav-shaped answers | Team Walking Skeleton |
| Local stack | Docker Compose in `infra/docker-compose/` with profiles `apps` and `observability` | Team Deployment |
| CI | GitHub Actions with path filters, gitleaks, SonarCloud, Trivy, Dependabot | Team Deployment; BR4.1 to BR4.4 |

## Notes

- The OpenTelemetry Collector and the browser SDK are new to the project documents but belong to OpenTelemetry, which is in the Tech Stack; they are added to the end-of-Inception documentation update for `docs/02` and `docs/08`.
- Keycloak, LocalStack, Mailpit and PostgreSQL start in the core stack (AC1.1.1) but no skeleton service uses them.
