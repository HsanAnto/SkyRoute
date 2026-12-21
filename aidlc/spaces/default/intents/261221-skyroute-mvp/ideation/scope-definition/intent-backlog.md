# Intent Backlog - SkyRoute MVP

Upstream inputs: `ideation/intent-capture/intent-statement.md` (intent statement), `ideation/feasibility/feasibility-assessment.md` (feasibility assessment), `ideation/feasibility/constraint-register.md` (constraint register). Scope: `scope-document.md`.

Prioritization: MoSCoW. Every item is a Must unless marked otherwise. Trim candidates are the only items that may be dropped, and only by your decision at a phase review when that phase runs over.

## Proto-Units

| ID | Proto-unit | Backlog items | Priority | Depends on | Learning topics (note and spike) |
| --- | --- | --- | --- | --- | --- |
| PU-0 | Foundation and walking skeleton | F0-1 to F0-6 | Must | - | Testcontainers; OpenTelemetry, Jaeger and correlation ID propagation |
| PU-1 | Search with one real provider | F1-1 to F1-7 | Must | PU-0 | Redis cache and quota counters (monthly and lifetime); WireMock contract stubs |
| PU-2 | Multi-provider comparison | F2-1 to F2-9 | Must | PU-1 | Resilience4j (timeout, retry, circuit breaker); parallel fan-out; chaos testing |
| PU-3 | Booking on SkyRoute Air | F3-1 to F3-11, plus the booking-events SNS topic | Must | PU-2 | OAuth2/OIDC with Keycloak; seat-hold concurrency; idempotency; orchestrated saga; transactional outbox; SNS on LocalStack |
| PU-DOC | Documentation update at the end of Inception | `docs/01`, `docs/03`, `docs/07`, `docs/09`, plus Inception decisions | Must | Inception approved | - |

## Item Priorities

| Item | Priority | Note |
| --- | --- | --- |
| F0-1 to F0-6 | Must | Phase 0 demo depends on all of them |
| F1-1, F1-3, F1-4, F1-5, F1-6, F1-7 | Must | Ignav's quota guard counts a lifetime total (constraint register C-F2) |
| F1-2 airport suggestions | Must | A static airport list instead of the open dataset is a trim candidate |
| F2-1, F2-2, F2-3, F2-4, F2-8 | Must | |
| F2-5 tags | Must for Cheapest and Fastest | The "Best" tag is a trim candidate |
| F2-6 chaos mode | Must (protected) | Proves the resilience criterion |
| F2-7 filters and sorting | Must for the core filters and sorting | Secondary filters, including the new duration filter, are trim candidates |
| F2-9 provider status | Must (protected) | Proves the resilience criterion |
| F3-1, F3-2, F3-5, F3-7 to F3-10 | Must | |
| F3-3 50-thread seat test | Must (protected) | |
| F3-4 booking state machine, idempotency, saga, expiration job | Must (idempotency protected) | |
| F3-6 transactional outbox | Must (protected) | Publishes to the booking-events SNS topic |
| Booking-events SNS topic on LocalStack (from F4-1) | Must | Queues, consumers and dead-letter queues stay in phase 4 |
| F3-11 end-to-end test | Must | Playwright limited to the main booking flow is a trim candidate |
| Delete-my-data endpoint | Could | Trim candidate |
| Learning notes and spikes, every phase | Must | |
| PU-DOC documentation update | Must | One update at the end of Inception, before any code |
| Phases 4 and 5 (except the SNS topic) | Won't (this intent) | |

## Trim Candidates (Could)

| Candidate | Phase | Fallback if trimmed |
| --- | --- | --- |
| Full open airport dataset | 1 | Static airport list |
| "Best" score tag | 2 | Cheapest and Fastest stay |
| Secondary filters, including duration | 2 | Core filters stay |
| Playwright beyond the main booking flow | 3 | The main booking flow stays covered |
| Delete-my-data endpoint | 3 | Not delivered in this intent |

## Never Trimmed

Chaos mode (F2-6), the provider status indicator (F2-9), the 50-thread seat test (F3-3), idempotency (F3-4, F3-5), the transactional outbox (F3-6), and partial results when a provider fails (F2-3).

## Dependencies Between Capabilities

```mermaid
flowchart LR
  PU0["PU-0 Foundation"] --> PU1["PU-1 Search, one provider"]
  PU1 --> PU2["PU-2 Comparison"]
  PU2 --> PU3["PU-3 Booking"]
  DOC["PU-DOC Docs update at end of Inception"] --> PU0
```

<!-- Text fallback: the documentation update comes first, at the end of Inception, before any code. Then PU-0 foundation, PU-1 search with one provider, PU-2 comparison and PU-3 booking, each depending on the previous one. -->

## Assumptions & Open Questions

None.
