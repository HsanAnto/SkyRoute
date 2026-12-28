# Project-Level Rules

> Project-specific specialisation and corrections. Loaded after `org.md` and
> `team.md` as strict-additive guidance.
> Populated by practices-discovery and the self-learning loop.

## Project Context

SkyRoute is a flight comparison and booking platform: Java/Spring Boot microservices, an Angular frontend and an AWS deployment. It is a personal portfolio project; it never sells real tickets or processes real payments.

The documentation in `docs/` is the source of truth for the product and its architecture. Read the relevant document before designing or changing anything:

- `docs/01-vision-and-scope.md` - goals, users, scope
- `docs/02-architecture.md` - services, ports, data ownership, communication, security, observability
- `docs/03-providers.md` - provider adapters, caching and quotas
- `docs/04-api-contracts.md` - public API, internal provider contract, events
- `docs/05-flows.md` - search fan-out, booking saga, states, seat concurrency, idempotency, outbox
- `docs/06-non-functional-requirements.md` - quality targets and testing strategy
- `docs/07-backlog.md` - phases, stories and definition of done
- `docs/08-infrastructure.md` - local environment, AWS, CI/CD, cost control
- `docs/09-conventions.md` - repository layout, Git workflow, code style, AI-assisted development
- `docs/adr/` - architecture decisions

`docs/` describes the system as it is. `aidlc/` records how each part was decided and built. When a decision in an intent becomes final, update `docs/` or add an ADR in the same piece of work.

## Way of Working

- **Integration branch**: main
- Work happens on short-lived branches named `feat/...`, `fix/...`, `docs/...` or `chore/...`, merged into `main` through a pull request.
- Commits follow Conventional Commits, scoped by service or area: `feat(search): add per-provider circuit breaker`.
- Every pull request lists which parts were AI-generated and how they were validated.
- English for code, documentation, commits and pull requests.

## Walking Skeleton

The first walking skeleton must run end to end with Docker Compose: Angular frontend, `api-gateway`, `search-service` and one provider adapter (`provider-ignav`, backed by WireMock in tests), with the correlation ID visible in the trace.

## Testing Posture

- Domain logic: unit tests with JUnit 5, Mockito and AssertJ; at least 80% coverage of the domain layer.
- Persistence, messaging and concurrency: integration tests with Testcontainers (PostgreSQL, Redis, LocalStack). No in-memory database substitutes.
- External providers: WireMock stubs. Automated tests never call real provider APIs.
- The seat-hold concurrency test (50 threads, exactly one winner) is mandatory for `skyroute-air`.
- Critical user flows are covered by Playwright end-to-end tests.

## Guard Policy

<!-- Project-specific. Mode: strict, relaxed, or off. Strict here holds for every intent, whatever one person asks in chat; relaxed or off here applies to every intent whose policy came from its scope, unless the person sets another; changing this line changes it. A section under the retired Change Control heading, written by an earlier release, is still read. -->

## Deployment

- Local development runs entirely on Docker Compose (`infra/docker-compose/`).
- AWS deployment (phase 5) uses Terraform and ECS Fargate, as described in `docs/08-infrastructure.md`.
- No cloud resource is created, changed or destroyed without explicit human approval.

## Code Style

- Each backend service follows the hexagonal layout in `docs/09-conventions.md` (`domain`, `application`, `adapters`, `config`); dependency rules are enforced with ArchUnit.
- Java is formatted with Spotless; Angular uses ESLint and Prettier, standalone components and signals for local state.
- REST APIs are versioned in the path (`/api/v1`), use JSON in camelCase, ISO-8601 dates and RFC 9457 Problem Details for errors.
- Money is always `{ "amount": "<decimal string>", "currency": "<ISO 4217>" }` in APIs and `BigDecimal` in Java.
- Configuration profiles: `local`, `test`, `aws`.

## Tech Stack

- Java 25 (LTS), Spring Boot 4, Maven Wrapper per service
- Spring Cloud Gateway, Resilience4j, Spring Data JPA, Flyway, Spring Cloud AWS
- PostgreSQL (one database per service), Redis
- Amazon SNS and SQS (LocalStack locally)
- Keycloak (local) and Amazon Cognito (AWS) for OAuth 2.0 / OIDC
- Angular (latest stable) with Angular Material
- Micrometer and OpenTelemetry; Prometheus, Grafana and Jaeger locally; CloudWatch and X-Ray on AWS
- Terraform, GitHub Actions

## Decided

DECIDED: Microservices architecture, one database per service (ADR 0001) (Stage project-definition, 2026-12-20)
DECIDED: Providers are Ignav, SerpApi Google Flights, Duffel in test mode and the simulated airline SkyRoute Air, all behind a common adapter contract (ADR 0002) (Stage project-definition, 2026-12-20)
DECIDED: Asynchronous messaging with SNS and SQS (ADR 0003) (Stage project-definition, 2026-12-20)
DECIDED: Single monorepo; services share only contracts (ADR 0004) (Stage project-definition, 2026-12-20)
DECIDED: Tech stack as listed above (ADR 0005) (Stage project-definition, 2026-12-20)
DECIDED: Bookings use an orchestrated saga in booking-service (ADR 0006) (Stage project-definition, 2026-12-20)

## Scope Overrides

<!-- Custom scope rules for this project. -->

## Forbidden

- NEVER commit secrets, API keys, tokens or `.env` files; provider keys live only in environment variables and AWS Secrets Manager (affirmed 2026-12-20)
- NEVER let a service read or write another service's database (affirmed 2026-12-20)
- NEVER share domain code between services; services share only OpenAPI and JSON Schema contracts (affirmed 2026-12-20)
- NEVER call real provider APIs from automated tests (affirmed 2026-12-20)
- NEVER represent money with floating-point types (affirmed 2026-12-20)
- NEVER store full card numbers; store only the last four digits and the brand (affirmed 2026-12-20)
- NEVER introduce a technology outside the Tech Stack without a new ADR (affirmed 2026-12-20)
- NEVER use emojis in code, documentation, commits or pull requests (affirmed 2026-12-20)

## Mandated

- ALWAYS define or update the OpenAPI or JSON Schema contract in `contracts/` before implementing an endpoint or event (affirmed 2026-12-20)
- ALWAYS require an `Idempotency-Key` on booking and payment mutations (affirmed 2026-12-20)
- ALWAYS hold seats with a single conditional database update so that only one request can win (affirmed 2026-12-20)
- ALWAYS publish domain events through the transactional outbox, and make every consumer idempotent (affirmed 2026-12-20)
- ALWAYS propagate `X-Correlation-Id` across HTTP calls and events (affirmed 2026-12-20)
- ALWAYS label Duffel test-mode offers as "Sandbox" in the API and the UI (affirmed 2026-12-20)
- ALWAYS keep every service runnable with `docker compose up` and documented in its own README (affirmed 2026-12-20)

## Corrections

<!-- Project-specific corrections from human feedback. -->
<!-- Format: NEVER/ALWAYS [behavior] (learned [date]) -->
- Keep the target architecture at full complexity; never simplify it for the learning curve, because learning it is the purpose of the project. Instead, every phase includes a learning plan: for each new concept, a short note in docs/learning/ (what it is, why it is used here, how it is implemented, how it is tested), a small spike before using it in production code, and the key decisions explained in the pull request. (learned 2026-12-21) <!-- cid:261221-skyroute-mvp:feasibility:6c2ba0cbb3e5eb45fc87b02784be8c3d331617b76d9e6154f2ace7348988095c -->
- Place each capability in the phase that docs/07-backlog.md assigns to it, and check the backlog story before placing one: for example, the per-provider circuit breaker and retries arrive in phase 2 with F2-3, not phase 1. (learned 2026-12-21) <!-- cid:261221-skyroute-mvp:nfr-design:be5c438caf2bcad28ec7e867a5637acbda552582cbd3c1507d0142901a8e8534 -->
- ALWAYS pick the next Unit from the delivery plan order, never by sorting Unit names. (learned 2026-12-21) <!-- cid:261221-skyroute-mvp:functional-design:440c46917d70ba3baa783df8fa0cfd3ef45983329e70b3edc2507a28286606c8 -->
- ALWAYS use obviously fake, low-entropy placeholder values for secrets in tests. (learned 2026-12-22) <!-- cid:261221-skyroute-mvp:code-generation:7bc7bf947d97a455e9c1810b714030bfb9aed6aacda6b3494b509ebd38939d40 -->
- NEVER open, read, count, search or copy any .env file by any command or tool, except .env.example. When a permission rule blocks an action, stop and ask me; never reach the same result another way. (learned 2026-12-28) <!-- cid:261221-skyroute-mvp:code-generation:3f96b70a353afb305f6c21c338e4953c3036079e61a5f12ae4e10e0727cc3a8c -->
