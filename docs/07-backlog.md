# 07 - Backlog

Every phase delivers a usable end-to-end product (backend and frontend). Estimates assume roughly 10 to 12 hours of work per week.

| Phase | Goal | Estimate |
| --- | --- | --- |
| 0 | Repository foundation and local environment | 1 week |
| 1 | Search with one real provider | 2 weeks |
| 2 | Multi-provider comparison | 2 weeks |
| 3 | Full booking on SkyRoute Air | 3 weeks |
| 4 | Events, notifications, Duffel and price alerts | 2 weeks |
| 5 | AWS deployment and complete CI/CD | 2 weeks |

**Definition of done (every story):** code reviewed in a pull request, tests passing, domain coverage of at least 80%, OpenAPI contract updated, service README updated, runs with `docker compose up`.

---

## Phase 0 - Foundation

- [ ] F0-1 Monorepo with the layout described in [Conventions](09-conventions.md), license and base configuration.
- [ ] F0-2 `docker-compose.yml` with PostgreSQL, Redis, Keycloak, LocalStack, Mailpit, Prometheus, Grafana and Jaeger.
- [ ] F0-3 Spring Boot service template (hexagonal layout, Actuator, OpenTelemetry, JSON logs, Flyway, Testcontainers).
- [ ] F0-4 `api-gateway` with routing, CORS and correlation ID.
- [ ] F0-5 Angular project with layout, routing, Angular Material and an HTTP client with a correlation interceptor.
- [ ] F0-6 GitHub Actions: build and tests per service (path filters) and `gitleaks`.
- [x] F0-7 AI-assisted development setup: AI-DLC for Claude Code, project rules in `aidlc/spaces/default/memory/project.md` and secret-access guardrails.

## Phase 1 - Search with one provider

**Backend**
- [ ] F1-1 `search-service`: `POST /api/v1/searches` endpoint and the common `Offer` model.
- [ ] F1-2 Airport autocomplete backed by an open dataset.
- [ ] F1-3 `provider-ignav`: adapter tested with WireMock; API key from an environment variable.
- [ ] F1-4 Per-provider Redis cache and quota counter.

**Frontend**
- [ ] F1-5 Search form (origin and destination autocomplete, dates, passengers, cabin).
- [ ] F1-6 Results list: price, times, duration, stops, airline.
- [ ] F1-7 "Book on..." button that opens the provider's link.

**Phase demo:** search BOG to MAD and see real prices.

## Phase 2 - Comparison

**Backend**
- [ ] F2-1 `skyroute-air`: routes, generated flights, inventory and dynamic pricing; internal search endpoint.
- [ ] F2-2 `provider-serpapi`: adapter and quota cut-off.
- [ ] F2-3 Parallel fan-out with timeouts, retry and a circuit breaker per provider (Resilience4j).
- [ ] F2-4 De-duplication by itinerary fingerprint and `alsoAvailableAt`.
- [ ] F2-5 "Cheapest", "Fastest" and "Best" tags (score based on price, duration and stops).
- [ ] F2-6 Chaos mode in `skyroute-air` and tests for partial results.

**Frontend**
- [ ] F2-7 Filters (stops, airline, departure time, price) and sorting.
- [ ] F2-8 Cross-provider comparison on each result card ("Available on 3 sites").
- [ ] F2-9 Provider status in the search (responded, cached, quota exhausted, error).

**Phase demo:** the same route compared across 3 providers; one provider is stopped and search still works.

## Phase 3 - Booking

**Backend**
- [ ] F3-1 Keycloak realm `skyroute`; gateway validates JWTs.
- [ ] F3-2 `skyroute-air`: seat map, hold with expiration, confirmation with PNR, release.
- [ ] F3-3 Concurrent test with 50 threads against the same seat.
- [ ] F3-4 `booking-service`: state machine, idempotency, saga and expiration job.
- [ ] F3-5 `payment-service`: idempotent simulated payments with test cards.
- [ ] F3-6 Transactional outbox in `booking-service`.

**Frontend**
- [ ] F3-7 Sign-in and sign-up (Authorization Code with PKCE).
- [ ] F3-8 Offer details and seat map.
- [ ] F3-9 Passenger details and checkout with a hold countdown (10 min).
- [ ] F3-10 Confirmation page and "My bookings" with cancellation.
- [ ] F3-11 Playwright end-to-end test of the full flow.

**Phase demo:** book a seat, try the same seat from another session and receive a conflict.

## Phase 4 - Events and alerts

- [ ] F4-1 SNS and SQS on LocalStack, one queue per consumer and dead-letter queues.
- [ ] F4-2 `notification-service`: booking emails (Mailpit locally).
- [ ] F4-3 `provider-duffel`: search and orders in test mode; the saga supports two `DIRECT` airlines.
- [ ] F4-4 `price-alert-service`: create alerts, scheduled re-search and `price.dropped`.
- [ ] F4-5 Frontend: alerts page and "Sandbox" label on Duffel offers.
- [ ] F4-6 (Optional) Progressive results with Server-Sent Events.

## Phase 5 - AWS

- [ ] F5-1 Terraform: VPC, ECR, ECS Fargate, ALB, RDS, ElastiCache, SNS/SQS, Secrets Manager, Cognito.
- [ ] F5-2 Frontend on S3 and CloudFront.
- [ ] F5-3 Pipeline: build, test, image, ECR, ECS deployment.
- [ ] F5-4 Observability: CloudWatch Logs, metrics, X-Ray and a dashboard.
- [ ] F5-5 AWS Budgets and a script to start and stop the environment.
- [ ] F5-6 Final README with demo, diagram and a short video.
