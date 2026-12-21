# Feasibility Assessment - SkyRoute MVP (phases 0 to 3)

Upstream input: `ideation/intent-capture/intent-statement.md` (intent statement). Answers: `ideation/feasibility/feasibility-questions.md` (Q1 to Q9).

## Verdict

**Feasible, with conditions.** The MVP described in the intent statement can be built by one developer on the agreed stack and a 16 GB machine, at zero provider spend. Three conditions apply:

1. The schedule grows from about 8 weeks to **11.5 weeks** (phases 0 to 3 at 1.5 / 2.5 / 3 / 4.5 weeks), because a learning plan is added to every phase (Q8, Q9). This supersedes the 8-week budget in the intent statement; Scope Definition and Delivery Planning should carry the new figures, and `docs/07-backlog.md` should be updated to match.
2. The real-provider allowance is scarce and partly **non-renewable**. Ignav's 1,000 free requests are a lifetime total; SerpApi gives 250 searches a month (Q2). Real calls are reserved for demos and manual checks, and everything else runs on WireMock stubs and the cache.
3. The local stack must be split into **Compose profiles** with capped container memory, because the full set of services does not fit comfortably in 16 GB (Q3).

## Technical Viability

| Area | Assessment | Basis |
| --- | --- | --- |
| Architecture | Viable. Microservices with one database per service, contract-first APIs, an orchestrated booking saga and hexagonal services are already decided (ADRs 0001 to 0006). The architecture is kept at full complexity on purpose: learning it is the project's goal (Q4). | ADRs, Q4 |
| Stack maturity | Viable, with a check. Java 25 and Spring Boot 4 are current releases. Spring Cloud Gateway, Resilience4j, Spring Cloud AWS and Testcontainers must be confirmed compatible with Spring Boot 4 in the phase 0 template spike before other services copy the template. | ADR 0005 |
| Real providers | Viable for demos. Neither key exists yet (Q1). Ignav is needed from phase 1 and SerpApi from phase 2. Automated tests never call them (project rule), so the missing keys block only the phase 1 and phase 2 demos, not development. | Q1, `docs/03-providers.md` |
| Provider quotas | Viable at zero spend if real calls are budgeted. Ignav's lifetime allowance needs a lifetime counter, not the monthly `quota:{provider}:{yyyy-MM}` key described in `docs/03-providers.md`; SerpApi keeps the monthly key and its 90% cut-off. | Q2 |
| Simulated airline | Viable and fully under our control: routes, inventory, pricing, holds and chaos mode cost nothing and need no external access. | `docs/03-providers.md` |
| Local resources | Viable with profiles. Phases 0 to 3 need 7 application services (api-gateway, search-service, provider-ignav, provider-serpapi, skyroute-air, booking-service, payment-service) plus the frontend, PostgreSQL, Redis and Keycloak. At about 384 MB of heap each (roughly 0.5 to 0.6 GB resident), the services take about 4 GB; infrastructure takes about 2 GB more, and the optional observability profile adds about 1 GB. That fits in 16 GB next to an IDE and a browser, but not with much headroom. | Q3 |
| CI | Viable. A public repository gets unlimited GitHub Actions minutes, so per-service Testcontainers builds and Playwright runs are not capped. | Q5 |
| Data protection | Low effort. Only demo data is used; minimal booking fields and no personal data in logs or traces are design rules, not extra features. | Q6 |

## Schedule Viability

| Phase | Original estimate | With learning time | Main new concepts (learning notes and spikes) |
| --- | --- | --- | --- |
| 0 - Foundation | 1 week | 1.5 weeks | Testcontainers, OpenTelemetry and Jaeger, correlation ID propagation |
| 1 - Search with one provider | 2 weeks | 2.5 weeks | Redis cache and quota counters, WireMock contract stubs |
| 2 - Comparison | 2 weeks | 3 weeks | Resilience4j (timeouts, retry, circuit breaker), parallel fan-out, chaos testing |
| 3 - Booking | 3 weeks | 4.5 weeks | OAuth2/OIDC with Keycloak, seat-hold concurrency, idempotency, orchestrated saga, transactional outbox |
| **Total** | **8 weeks** | **11.5 weeks** | |

At 10 to 12 hours a week with no known interruptions (Q7), 11.5 weeks is achievable. A phase runs over when it passes its new estimate by more than one week, and the trim rule from the intent statement applies then. Phase 3 carries the most risk: it has the most new concepts and the largest estimate.

## Risk Analysis Summary

The full register is in `raid-log.md`. The highest risks:

| Risk | Likelihood | Impact | Response |
| --- | --- | --- | --- |
| Ignav's lifetime allowance runs out before the phase 1 to 3 demos | Medium | High: no more real prices from Ignav | Lifetime counter with a hard cut-off, 30-minute cache, WireMock for development, a call budget per demo |
| Spring Boot 4 incompatibility in a Spring Cloud or test library | Medium | Medium: delays the phase 0 template | Spike in phase 0; pin versions that work together |
| Phase 3 runs over (sagas, outbox, OAuth2 together) | Medium | Medium | Spikes first; the phase 3 trim candidates from the intent statement |
| The 16 GB machine slows down with the full stack | Medium | Low | Compose profiles, memory caps, optional observability |
| The outbox in phase 3 has no event bus to publish to, because SNS and SQS arrive in phase 4 | High | Medium | Decide in Inception: publish to LocalStack SNS from phase 3 (LocalStack is already in the phase 0 Compose file), or relay to a log or table until phase 4 |

## Documentation to Update

The documents in `docs/` are the source of truth, so these differences should be resolved as part of this intent:

- `docs/03-providers.md`: Ignav's allowance is a lifetime total, not monthly. Its quota counter and cut-off need a lifetime rule.
- `docs/07-backlog.md`: the phase estimates become 1.5 / 2.5 / 3 / 4.5 weeks, and the learning plan (notes in `docs/learning/`) is added to every phase.
- `docs/01-vision-and-scope.md`: the search-speed criterion says "4 providers"; the MVP measures it with 3 (intent-capture Q2).
- `docs/09-conventions.md`: add `docs/learning/` to the repository layout.

## Assumptions & Open Questions

- Spring Boot 4 compatibility of Spring Cloud Gateway, Resilience4j, Spring Cloud AWS and Testcontainers is assumed; the phase 0 spike confirms it. [assumption]
- The provider terms in `docs/03-providers.md` (checked in December 2026) are assumed unchanged until each key is requested. [assumption]
- The memory figures above are estimates, not measurements; phase 0 measures the real usage. [assumption]
