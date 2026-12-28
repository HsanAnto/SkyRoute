# 06 - Non-functional requirements

| Area | Requirement | Verification |
| --- | --- | --- |
| Performance | Search p95 with the 3 MVP providers, also with one provider failing (4 providers once Duffel joins in phase 4): under 5 s one way, under 10 s round trip, under 300 ms when cached. Ignav alone takes about 3.6 s one way and 7.6 s round trip | Grafana dashboard "Search across providers" for the whole search, measured at the gateway by trip type with stored answers apart, and "Ignav response times" for real calls to Ignav; and the k6 load test (`scripts/load-test.sh`, `tests/load/README.md`) with 10 travelers at once, with SkyRoute Air working and then failing every call, and WireMock answering Ignav in about 3.6 s one way and 7.6 s round trip, and SerpApi in 1,000 to 2,000 ms |
| Performance | Seat hold p95 under 500 ms | k6 load test in phase 3 |
| Performance | Phase 0 stub search p95 under 1 s on the local stack (informative) | `scripts/measure-search.sh` |
| Startup | Core containers healthy within 180 s, the `apps` and `observability` profiles within 5 minutes | `scripts/verify.sh` |
| Resilience | An outage of any single provider does not prevent searching | SkyRoute Air chaos mode and WireMock fault injection |
| Consistency | A seat is never booked twice | Concurrent test with 50 threads (Testcontainers) |
| Consistency | Every confirmed booking has its event, and no event exists for an unsaved booking | Transactional outbox and an integration test with LocalStack SNS |
| Idempotency | Booking and payment retries never create duplicates | API tests reusing the same `Idempotency-Key` |
| Security | No secrets in the repository; provider keys only in environment variables | `gitleaks` in CI |
| Security | Booking endpoints require a valid JWT; users can only access their own bookings | Security tests per service |
| Security | No critical vulnerabilities in dependencies or images | Dependabot and image scanning (Trivy) |
| Privacy | No passenger names, emails, birth dates or card numbers in logs, traces or events | Log and trace inspection test in phase 3 |
| Observability | Every request is traceable end to end through a correlation ID, from the browser to the last service | Trace visible in Jaeger (or X-Ray); `verify.sh` finds it by `correlation.id` |
| Quality | At least 80% line coverage of each service's domain layer and at least 70% of each service as a whole; no blocking static-analysis issues; formatting and lint clean | JaCoCo floors, SonarCloud, Spotless and ESLint in CI |
| Maintainability | Every service starts with `docker compose up` and has its own README | Pull request review |
| Accessibility | Frontend works with the keyboard alone, meets WCAG 2.1 AA contrast and never shows status by color alone | axe in CI with no serious or critical violations: the built search page, and five states of both pages in light and dark (Playwright) |
| Resources | The full phase 3 stack runs on a 16 GB machine | Every container has a memory limit, the sum stays under 8 GB (checked by `verify.sh`); each Spring Boot service has a heap cap of at most 384 MB (`search-service` and `api-gateway` 384 MB, `provider-ignav` 256 MB), which the last step of the complete load test tries with the largest answers |
| Cost | Zero spend in the MVP: no paid provider plan and no cloud resource. From phase 5, AWS spending is controlled | Quota counters and daily caps; AWS Budgets alert; services can be scaled to zero (`desired_count = 0`) |

## How the 95% targets of the search are proven

Two measurements answer two different questions:

- **The load test** (k6, 10 travelers at once, every site simulated, stand-ins for SerpApi and SkyRoute Air until F2-2 and F2-1) proves SkyRoute's own part: what it adds to the slowest site, under load and with one site failing. It fails when a target is missed. The simulated time of Ignav is fixed at what the real one took in a few calls, so it cannot say how fast the real Ignav is.
- **The dashboard "Search across providers"** collects the time of every search at the gateway. Only real searches show how often the real Ignav is slower than expected.

Complete run of 2026-12-28; every step and the memory are in `tests/load/README.md`:

| Search | Searches | p95 | Target | SkyRoute's own work, p95 (under 200 ms) |
| --- | --- | --- | --- | --- |
| One way | 200 | 3,686 ms | under 5 s | 25 ms |
| Round trip | 200 | 7,658 ms | under 10 s | 25 ms |
| One way, SkyRoute Air failing | 200 | 3,652 ms | under 5 s | 24 ms |
| Round trip, SkyRoute Air failing | 200 | 7,646 ms | under 10 s | 19 ms |
| Stored | 500 | 127 ms | under 300 ms | 15 ms |

70 rounds of 20 searches at once had no failure either; the slowest search took 3,706 ms. The targets with the real Ignav are not proven yet: too few real searches have been made.

## Testing strategy

| Level | Tools | Scope |
| --- | --- | --- |
| Unit | JUnit 5, Mockito, AssertJ | Domain: pricing, normalization, de-duplication, state machine |
| Architecture | ArchUnit | Hexagonal dependency rules in every backend service |
| Integration | Spring Boot Test, Testcontainers (PostgreSQL, Redis; LocalStack from phase 3) | Repositories, messaging, concurrency. No in-memory database substitutes |
| Contract | WireMock (external providers), validation against the OpenAPI files in `contracts/` | Adapters and public API |
| Frontend | Vitest with Angular Testing Library | Components and services |
| End-to-end | `scripts/verify.sh`, then Playwright in Chromium and Firefox (Safari is not checked), growing per phase: search in phase 1, comparison in phase 2, booking in phase 3 | Against the Compose stack on every pull request to `main` |
| Load | k6 | Search in phase 2: a short run on every pull request that starts the stack, the complete one on the developer's machine before merging. Seat hold in phase 3 |

Test-first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results); test-after for adapters and the frontend. Automated tests never call real provider APIs.
