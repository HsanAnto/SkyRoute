# 07 - Backlog

Every phase delivers a usable end-to-end product (backend and frontend). Estimates assume roughly 10 to 12 hours of work per week and include the learning plan.

| Phase | Goal | Estimate |
| --- | --- | --- |
| 0 | Repository foundation, local environment and walking skeleton | 1.5 weeks |
| 1 | Search with one real provider | 2.5 weeks |
| 2 | Multi-provider comparison | 3 weeks |
| 3 | Full booking on SkyRoute Air | 4.5 weeks |
| 4 | Events, notifications, Duffel and price alerts | 2 weeks |
| 5 | AWS deployment and complete CI/CD | 2 weeks |

The MVP is phases 0 to 3 (11.5 weeks). Phases run in order: a phase's production code starts only after the previous phase's demo works and its review is done.

**Learning plan (every phase):** each new concept gets a short note in `docs/learning/` (what it is, why it is used here, how it is implemented, how it is tested) and a small spike before the production code that uses it; the key decisions are explained in the pull request.

**Trim rule:** a phase runs over when it passes its estimate by more than one week. The owner then decides at that phase's review what to trim, choosing only from the items marked *trim candidate* below.

**Definition of done (every story):** code reviewed in a pull request, tests passing, at least 80% line coverage of the domain layer and at least 70% of the service as a whole, OpenAPI contract updated, service README updated, runs with `docker compose up`.

---

## Phase 0 - Foundation

- [x] F0-1 Monorepo with the layout described in [Conventions](09-conventions.md), license and base configuration.
- [x] F0-2 `docker-compose.yml` with PostgreSQL, Redis, Keycloak, Mailpit, Prometheus, Grafana, Jaeger and the OpenTelemetry Collector, in profiles (core, `apps`, `observability`) with a memory limit on every container. LocalStack joins in phase 3 (F3-12).
- [x] F0-3 Spring Boot service template (hexagonal layout, Actuator, OpenTelemetry, JSON logs, Testcontainers, ArchUnit, JaCoCo floors, Spotless). Flyway joins with the first service that has a database (`skyroute-air`, F2-1).
- [x] F0-4 `api-gateway` with routing, CORS and correlation ID.
- [x] F0-5 Angular project with layout, routing, Angular Material and one HTTP client (`ApiClient`, the only way the frontend calls the gateway) that adds a correlation ID to every call.
- [x] F0-6 GitHub Actions: build and tests per service (path filters), `gitleaks`, SonarCloud, Trivy and Dependabot.
- [x] F0-7 AI-assisted development setup: AI-DLC for Claude Code, project rules in `aidlc/spaces/default/memory/project.md` and secret-access guardrails.
- [x] F0-8 Walking skeleton: a stub `search-service` and a stub `provider-ignav` backed only by WireMock, so the frontend, `api-gateway`, `search-service` and the adapter run end to end with one trace in Jaeger; checked by `scripts/verify.sh`.

**Phase demo:** `docker compose up` starts the stack; the Angular page reaches the stub search through the gateway; one correlation ID is visible end to end in Jaeger; CI is green on GitHub.

## Phase 1 - Search with one provider

**Backend**
- [x] F1-1 `search-service`: `POST /api/v1/searches` endpoint and the common `Offer` model.
- [x] F1-2 Airport autocomplete backed by an open dataset (trim candidate: a static airport list).
- [x] F1-3 `provider-ignav`: adapter tested with WireMock; API key from an environment variable; WireMock by default in `local` and `test`.
- [x] F1-4 Per-provider Redis cache, the Ignav lifetime quota counter and the daily cap.

**Frontend**
- [x] F1-5 Search form (origin and destination autocomplete, dates, passengers, cabin).
- [x] F1-6 Results list: price, times, duration, stops, airline.
- [x] F1-7 "Book on..." button that opens the provider's link.

**Phase demo:** search BOG to MAD and see real prices.

## Phase 2 - Comparison

**Backend**
- [ ] F2-1 `skyroute-air`: routes, generated flights, inventory and dynamic pricing; internal search endpoint; its own database with Flyway (the first Flyway use in the project).
- [ ] F2-2 `provider-serpapi`: adapter and monthly quota cut-off.
- [x] F2-3 Parallel fan-out with timeouts, retry and a circuit breaker per provider (Resilience4j). SerpApi and SkyRoute Air are WireMock stand-ins until F2-2 and F2-1.
- [x] F2-4 De-duplication by itinerary fingerprint and `alsoAvailableAt`, in the answer of the search. The page shows it with F2-8.
- [x] F2-5 "Cheapest", "Fastest" and "Best" tags (score based on price, duration and stops; "Best" is a trim candidate), in the answer of the search. The page does not show them yet.
- [ ] F2-6 Chaos mode in `skyroute-air` and tests for partial results.
- [x] F2-10 Quota calls already used: a setting such as `IGNAV_CALLS_ALREADY_USED` (default 0) that `search-service` adds to the lifetime counter, so the count never starts from zero after Redis data is lost and can match Ignav's own figure. On 2026-12-22 Ignav had received 9 real calls and the counter said 7, so the setting would be 2; after a loss of the Redis data it would be Ignav's own figure. The limit check, the 90% cut-off, the metric and the README all use the sum. Follow-up of phase 1.
- [x] F2-11 End-to-end search time by trip type (one way, round trip), measured at the gateway and shown on the Grafana dashboard next to Ignav's own time, to verify the 95% targets together with the k6 load test of this phase. Stored answers have their own target (300 ms), so they are shown apart. The gateway does not read the search: `search-service` names the trip type in the internal header `X-Search-Summary`, which the gateway removes. The dashboard is "Search across providers". Follow-up of phase 1.

**Frontend**
- [ ] F2-7 Filters (stops, airline, departure time, price) and sorting; secondary filters such as total duration are a trim candidate.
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
- [ ] F3-12 LocalStack in the Compose stack (with `LOCALSTACK_AUTH_TOKEN` from a free LocalStack account, read from the shell locally and from a repository secret in CI) and one SNS topic for booking events, which the outbox publishes to. Pulled forward from F4-1.
- [ ] F3-13 Delete-my-data endpoint for bookings (trim candidate).

**Frontend**
- [ ] F3-7 Sign-in and sign-up (Authorization Code with PKCE).
- [ ] F3-8 Offer details and seat map.
- [ ] F3-9 Passenger details and checkout with a hold countdown (10 min).
- [ ] F3-10 Confirmation page and "My bookings" with cancellation.
- [ ] F3-11 Playwright end-to-end test of the full flow (trim candidate: the main booking flow only).

**Phase demo:** book a seat, try the same seat from another session and receive a conflict.

## Phase 4 - Events and alerts

- [ ] F4-1 SQS on LocalStack, one queue per consumer and dead-letter queues (the booking-events topic already exists from F3-12); payment events.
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
