# Constraint Register - SkyRoute MVP (phases 0 to 3)

Upstream input: `ideation/intent-capture/intent-statement.md` (intent statement). Answers: `ideation/feasibility/feasibility-questions.md`.

Every constraint below is fixed for this intent. Changing one needs your decision, and for the technical ones a new or updated ADR.

## Technical

| ID | Constraint | Source |
| --- | --- | --- |
| C-T1 | Microservices with one database per service; no service reads or writes another service's database | ADR 0001, project rules |
| C-T2 | Tech stack: Java 25, Spring Boot 4, Spring Cloud Gateway, Resilience4j, Spring Data JPA, Flyway, PostgreSQL, Redis, Keycloak, Angular with Angular Material, Micrometer and OpenTelemetry. Nothing outside it without a new ADR | ADR 0005, project rules |
| C-T3 | Single monorepo; services share only OpenAPI and JSON Schema contracts, never domain code | ADR 0004, project rules |
| C-T4 | Contract first: the contract in `contracts/` is written before the endpoint or event | Project rules |
| C-T5 | Hexagonal layout per service, enforced with ArchUnit | Project rules |
| C-T6 | Money is a decimal string with an ISO 4217 currency in APIs and `BigDecimal` in Java; never floating point | Project rules |
| C-T7 | Seat holds use a single conditional database update; booking and payment mutations require an `Idempotency-Key`; events go through the transactional outbox, and consumers are idempotent | Project rules |
| C-T8 | `X-Correlation-Id` is propagated across every HTTP call and event | Project rules |
| C-T9 | The target architecture is not simplified for the learning curve | Q4 |

## Environment

| ID | Constraint | Source |
| --- | --- | --- |
| C-E1 | Everything runs locally with Docker Compose; every service starts with `docker compose up` and has its own README | Project rules |
| C-E2 | The development machine has 16 GB of memory: Compose profiles per phase or demo, capped memory per Spring Boot container (for example `-Xmx384m`), and Prometheus, Grafana and Jaeger in an optional observability profile | Q3 |
| C-E3 | No cloud resources in this intent (AWS is phase 5), and none ever without your explicit approval | Intent statement, project rules |

## Provider and Financial

| ID | Constraint | Source |
| --- | --- | --- |
| C-F1 | Zero spend on provider APIs; revisit only if demos run out | Q2 |
| C-F2 | Ignav: 1,000 free requests in total for the project's lifetime; the quota guard tracks a lifetime count | Q2 |
| C-F3 | SerpApi: 250 searches per month, reset monthly; cut-off at 90% | Q2, `docs/03-providers.md` |
| C-F4 | Automated tests never call real provider APIs; WireMock stubs stand in for them | Project rules |
| C-F5 | Provider keys live only in environment variables (a local `.env` that is never committed) | Project rules |
| C-F6 | No provider key exists yet: Ignav is needed by the phase 1 demo, SerpApi by the phase 2 demo | Q1 |

## Organizational and Schedule

| ID | Constraint | Source |
| --- | --- | --- |
| C-O1 | One developer, who is also the only stakeholder and decision-maker | Intent statement |
| C-O2 | 10 to 12 hours per week, with no known interruptions | Intent statement, Q7 |
| C-O3 | Phase estimates with learning time: 1.5 / 2.5 / 3 / 4.5 weeks (11.5 in total); a phase runs over when it passes its estimate by more than one week | Q8, Q9, intent statement |
| C-O4 | Every phase includes a learning plan: per new concept, a note in `docs/learning/` (what it is, why it is used here, how it is implemented, how it is tested), a spike before production code, and key decisions explained in the pull request | Q4 |
| C-O5 | Work goes through short-lived branches and pull requests that list the AI-generated parts and how they were validated; Conventional Commits | Project rules |
| C-O6 | The repository is public from the start | Q5 |

## Regulatory and Data Protection

| ID | Constraint | Source |
| --- | --- | --- |
| C-R1 | No real tickets or payments; full card numbers are never stored, only the last four digits and the brand | Intent statement, project rules |
| C-R2 | Collect only the fields a booking needs | Q6 |
| C-R3 | Never write personal data (names, emails, birth dates, document numbers) to logs or traces | Q6 |
| C-R4 | The demo is labelled as test data only | Q6 |
| C-R5 | No secrets in the repository; `gitleaks` runs in CI | Project rules, `docs/06-non-functional-requirements.md` |

## Assumptions & Open Questions

None.
