# RAID Log - SkyRoute MVP (phases 0 to 3)

Upstream input: `ideation/intent-capture/intent-statement.md` (intent statement). Answers: `ideation/feasibility/feasibility-questions.md`. Constraints: `constraint-register.md`.

Owner of every item: you (the only stakeholder, per the intent statement).

## Risks

| ID | Risk | Likelihood | Impact | Mitigation | Trigger to act |
| --- | --- | --- | --- | --- | --- |
| R1 | Ignav's one-time allowance of 1,000 requests runs out before the phase 3 demo | Medium | High | Lifetime counter with a hard cut-off; 30-minute cache; WireMock for development and tests; a call budget per demo; real calls only for demos and manual checks | Lifetime usage passes 50% before phase 2 ends |
| R2 | SerpApi's 250 monthly searches run out during phase 2 development | Medium | Medium | Called only on a cache miss; 90% cut-off; WireMock for development | Monthly usage passes 70% |
| R3 | A Spring Cloud or test library is not yet compatible with Spring Boot 4 | Medium | Medium | Phase 0 template spike; pin a compatible set of versions before other services copy the template | The spike fails to start Gateway, Resilience4j or Testcontainers |
| R4 | Phase 3 runs over: saga, outbox, idempotency, OAuth2/OIDC and seat concurrency are all new at once | Medium | Medium | Spikes before production code; phase 3 trim candidates (the "Best" tag, a delete-my-data endpoint, Playwright limited to the main flow) | Phase 3 passes 4.5 weeks plus one |
| R5 | The 16 GB machine becomes slow or swaps with the full stack | Medium | Low | Compose profiles; memory caps; observability only when needed | Builds or tests slow down noticeably with the stack up |
| R6 | Provider terms or API shapes changed since they were checked in December 2026 | Low | High | Check each provider's site when requesting its key; the adapter contract isolates changes | A key request shows different limits or endpoints |
| R7 | Personal data leaks into logs or traces through default framework logging | Medium | Medium | Log masking rules and a test that checks log output for personal fields | A review finds a name, email or birth date in a log line |
| R8 | The public repository exposes a secret by mistake | Low | High | `.env` in `.gitignore`, `.env.example` only, `gitleaks` in CI from phase 0 | `gitleaks` reports a finding |

## Assumptions

| ID | Assumption | Validated by | Status |
| --- | --- | --- | --- |
| A1 | Spring Cloud Gateway, Resilience4j, Spring Cloud AWS and Testcontainers support Spring Boot 4 | Phase 0 template spike | Unvalidated |
| A2 | The provider limits in `docs/03-providers.md` still hold | Signing up for each key | Unvalidated |
| A3 | About 384 MB of heap per service is enough for the MVP services | Phase 0 and phase 3 measurements | Unvalidated |
| A4 | The OurAirports dataset's license allows its use in a public repository (`docs/02-architecture.md` flags it as unverified) | Checking the license in phase 1; a static list is the fallback trim candidate | Unvalidated |

## Issues

| ID | Issue | Impact | Resolution path |
| --- | --- | --- | --- |
| I1 | The transactional outbox is built in phase 3 (F3-6), but SNS and SQS arrive only in phase 4 (F4-1). In phase 3 the outbox has nowhere defined to publish | The "every confirmed booking has its event" requirement cannot be verified end to end in phase 3 | Decide in Inception: publish to LocalStack SNS from phase 3 (LocalStack is already in the phase 0 Compose file), or deliver the outbox with a relay whose target arrives in phase 4 |
| I2 | `docs/03-providers.md` describes a monthly quota key for every provider; Ignav's allowance is a lifetime total | The documented quota design is wrong for Ignav | Update `docs/03-providers.md` and design a lifetime counter for Ignav |
| I3 | `docs/07-backlog.md` and the intent statement say about 8 weeks; the agreed estimate is now 11.5 weeks | The phase-review overrun rule would use the wrong figures | Carry the new figures into Scope Definition and Delivery Planning; update `docs/07-backlog.md` |
| I4 | `docs/01-vision-and-scope.md` measures search speed with 4 providers; the MVP has 3 | The docs disagree with the agreed MVP target | Update the success criterion or note the MVP target |
| I5 | `docs/01-vision-and-scope.md` lists filtering and sorting by duration, while backlog item F2-7 lists filters for stops, airline, departure time and price | The scope of the filters is unclear | Settle in Requirements Analysis |

## Dependencies

| ID | Dependency | Needed by | Status |
| --- | --- | --- | --- |
| D1 | Ignav API key | Phase 1 demo | Not requested (Q1) |
| D2 | SerpApi API key | Phase 2 demo | Not requested (Q1) |
| D3 | OurAirports open dataset (or a static airport list) | Phase 1 airport suggestions | License to check (A4) |
| D4 | Container images for PostgreSQL, Redis, Keycloak, LocalStack, Mailpit, Prometheus, Grafana and Jaeger | Phase 0 | Public images, no account needed |
| D5 | GitHub repository and Actions | Phase 0 CI | Public repository (Q5) |

## Assumptions & Open Questions

- A1 to A4 above are unvalidated assumptions, each with the check that settles it. [assumption]
