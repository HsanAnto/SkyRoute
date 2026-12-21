# Team-Level Rules

> This team's affirmed practices and corrections. Loaded after `org.md` as
> strict-additive guidance.
> Populated by the practices-discovery affirmation gate. Edit at the gate,
> not directly.

## Way of Working

- **Integration branch**: main
- **Changes reach main**: by pull request
- `main` is the protected default branch. We never commit to it directly; every change arrives through a pull request.
- We work on short-lived branches named `feat/...`, `fix/...`, `docs/...` or `chore/...`, one concern per branch, and keep pull requests small.
- Commits follow Conventional Commits, scoped by service or area: `feat(search): add per-provider circuit breaker`.
- Pull requests are squash-merged into `main`, so each pull request lands as one Conventional Commit and `main` stays linear. Construction worktree merges use the same squash strategy.
- Every pull request carries a description, screenshots for frontend changes, the definition-of-done checklist from `docs/07-backlog.md`, which parts were AI-generated and how they were validated, and the key decisions of any new concept from the phase learning plan.
- No generated code is merged without tests that cover it and a human review. As a solo developer, the author is the reviewer: the review is a read of the full diff plus green CI before merging.
- Phase order is 0, 1, 2, 3. A phase's production code starts only after the previous phase's demo works and its review is done; spikes and `docs/learning/` notes for the next phase may start earlier. Inside a phase, the spike for each new concept comes before the production code that uses it.
- English for code, documentation, commits and pull requests. No emojis anywhere.
- Releases are marked with semantic version tags `vX.Y.Z` on `main`; there are no long-lived release or develop branches.

## Walking Skeleton

- Yes: we build a thin end-to-end slice first, before the real features go in.
- The skeleton is part of phase 0, the first Unit of this intent. Phase 0 includes a stub `search-service` endpoint and a stub `provider-ignav` adapter backed only by WireMock, so the Angular frontend, `api-gateway`, `search-service` and one provider adapter run end to end with Docker Compose, with the correlation ID visible in the trace in Jaeger.
- Phase 1 replaces the stubs with the real `search-service` and `provider-ignav` (stories F1-1 and F1-3); the skeleton does not pull any other phase-1 story forward.
- The skeleton is verified by a real end-to-end run (`docker compose up`, a request from the frontend through the gateway and `search-service` to the adapter, and the trace in Jaeger) and approved before later Units start.

## Testing Posture

- **Methodology**: custom
- **Methodology evidence**: Interview Q3 chose a mixed cadence: test-first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results), test-after for adapters and the frontend. No single methodology value covers both, so the value is `custom`.
- **Ordering**: We write the failing tests first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results) and then implement them, while for adapters and the frontend we implement each layer first and then write and run its tests before moving on.
- Tests are a first-class deliverable of every story; the definition of done requires tests passing. A phase's spikes come before production code and are not held to this ordering.
- Coverage floors, measured with JaCoCo and enforced in CI: at least 80% line coverage of each service's domain layer, and at least 70% line coverage of each service as a whole.
- Domain logic: unit tests with JUnit 5, Mockito and AssertJ.
- Persistence, messaging and concurrency: integration tests with Spring Boot Test and Testcontainers (PostgreSQL, Redis, LocalStack). No in-memory database substitutes.
- External providers: WireMock stubs. Automated tests never call real provider APIs.
- Contracts: adapters and the public API are validated against the OpenAPI and JSON Schema files in `contracts/`.
- The seat-hold concurrency test (50 threads against the same seat, exactly one winner) is mandatory for `skyroute-air`.
- Idempotency: API tests reuse the same `Idempotency-Key` and prove that retries never create duplicates.
- Security: per-service tests prove that booking endpoints require a valid JWT and that users can only access their own bookings.
- Architecture: ArchUnit tests enforce the hexagonal dependency rules in every backend service.
- Frontend: component and service tests with Vitest and Angular Testing Library; accessibility checked with axe in CI.
- End to end: Playwright grows with each phase (search in phase 1, comparison in phase 2, booking in phase 3) and runs through `e2e.yml` against the Compose stack on pull requests to `main`.
- Load: k6 against the p95 targets in `docs/06-non-functional-requirements.md`: search in phase 2 with one provider failing, seat hold in phase 3.
- Static analysis: SonarCloud in CI, with no blocking issues.
- CI runs every test level above before merge; a failing check blocks the pull request. Coverage floors and quality targets are never lowered to make a step pass.

## Guard Policy

<!-- Affirmed by the team. Mode: strict, relaxed, or off. Strict here holds for every intent, whatever one person asks in chat; relaxed or off here applies to every intent whose policy came from its scope, unless project.md or the person sets another; changing this line changes it. A section under the retired Change Control heading, written by an earlier release, is still read. -->

## Deployment

- In this intent (phases 0 to 3) the only environment is local: everything runs on Docker Compose from `infra/docker-compose/` (`docker compose up -d` for infrastructure, `--profile apps` for the services). There is no staging or production environment, so there is no deploy-on-merge to staging in this intent.
- Every service stays runnable with `docker compose up` and documented in its own README.
- "Deployed" for a phase means its demo runs end to end on the local Compose stack and the Playwright suite passes against it.
- CI is GitHub Actions: `ci-<service>.yml` per service with path filters (build, tests, coverage, SonarCloud analysis, secret scanning with `gitleaks`), `ci-frontend.yml` (lint, tests, axe, build) and `e2e.yml` on pull requests to `main`. Dependabot and Trivy image scanning cover dependencies and images.
- Rollback is reverting the squash commit on `main` and restarting the Compose stack.
- Flyway migrations are forward-only and stay compatible with the previous version: we add first and remove in a later change (expand, then contract).
- AWS deployment belongs to phase 5, outside this intent: Terraform and ECS Fargate, `deploy.yml` triggered by `v*` tags or manual dispatch, images in ECR tagged by version, AWS credentials through GitHub OIDC.
- No cloud resource is created, changed or destroyed without explicit human approval.

## Code Style

- Each backend service follows the hexagonal layout in `docs/09-conventions.md` (`domain`, `application`, `adapters`, `config`); the domain has no Spring dependencies, and dependency rules are enforced with ArchUnit.
- Java is formatted with Palantir Java Format under Spotless; the Spotless check runs in CI and blocks the pull request.
- Angular uses ESLint and Prettier, standalone components and signals for local state; lint runs in CI and blocks the pull request.
- Naming is language-idiomatic (camelCase in Java and TypeScript); there are no project-wide rename rules.
- REST APIs are versioned in the path (`/api/v1`), use JSON in camelCase, ISO-8601 dates and RFC 9457 Problem Details for errors.
- Money is `{ "amount": "<decimal string>", "currency": "<ISO 4217>" }` in APIs and `BigDecimal` in Java.
- Configuration profiles: `local`, `test`, `aws`.
- Agents read the project's formatter and linter configuration first; a style suggestion is made only where those tools do not already cover it.
## Forbidden

<!-- Team-specific forbidden patterns -->

## Mandated

<!-- Team-specific mandates -->

## Corrections

<!-- Self-learning loop appends here. -->
