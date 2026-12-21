# 06 - Non-functional requirements

| Area | Requirement | Verification |
| --- | --- | --- |
| Performance | Search p95 under 5 s with 4 providers; under 300 ms when cached | Micrometer metrics and a load test with k6 or Gatling |
| Performance | Seat hold p95 under 500 ms | Load test |
| Resilience | An outage of any single provider does not prevent searching | SkyRoute Air chaos mode and WireMock fault injection |
| Consistency | A seat is never booked twice | Concurrent test with 50 threads (Testcontainers) |
| Consistency | Every confirmed booking has its event | Transactional outbox and an integration test |
| Idempotency | Booking and payment retries never create duplicates | API tests reusing the same `Idempotency-Key` |
| Security | No secrets in the repository | `gitleaks` in CI |
| Security | Booking endpoints require a valid JWT; users can only access their own bookings | Security tests per service |
| Security | No critical vulnerabilities in dependencies or images | Dependabot and image scanning (Trivy) |
| Observability | Every request is traceable end to end through a correlation ID | Trace visible in Jaeger or X-Ray |
| Quality | Domain coverage of at least 80%; no blocking static-analysis issues | JaCoCo and SonarQube/SonarCloud in CI |
| Maintainability | Every service starts with `docker compose up` and has its own README | Pull request review |
| Accessibility | Frontend is keyboard-navigable and meets WCAG AA contrast | Lighthouse or axe in CI |
| Cost | AWS spending is controlled | AWS Budgets alert; services can be scaled to zero (`desired_count = 0`) |

## Testing strategy

| Level | Tools | Scope |
| --- | --- | --- |
| Unit | JUnit 5, Mockito, AssertJ | Domain: pricing, normalization, de-duplication, state machine |
| Integration | Spring Boot Test, Testcontainers (PostgreSQL, Redis, LocalStack) | Repositories, messaging, concurrency |
| Contract | WireMock (external providers), validation against OpenAPI | Adapters and public API |
| Frontend | Jest or Vitest with Angular Testing Library | Components and services |
| End-to-end | Playwright | Search, select, seat, pay, view booking |
| Load | k6 or Gatling | Search and seat hold |
