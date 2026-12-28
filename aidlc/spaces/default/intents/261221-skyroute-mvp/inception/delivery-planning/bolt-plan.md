# Bolt Plan - SkyRoute MVP

A Bolt is one build pass over one Unit of Work (Q2) that ends in something that runs and is checked. The walking skeleton is the thinnest end-to-end slice of the system, built first to prove that the parts connect. Bolts run one after another, built by one developer with AI assistance (`Construction Iteration: unit-major`, `Construction Execution: serial`).

Inputs: `inception/requirements-analysis/requirements.md` (NFR targets behind the load and concurrency checks); `inception/domain-design/components.md` (the services each Unit builds); `inception/units-generation/unit-of-work.md`, `unit-of-work-dependency.md`, `unit-of-work-story-map.md`; `inception/contract-design/contract-summary.md`; `inception/practices-discovery/team-practices.md`; `docs/07-backlog.md`. Answers: `delivery-planning-questions.md` Q1 to Q4.

## Rules that apply to every Bolt

- Opens with the spikes and `docs/learning/` notes for the new concepts it introduces (Q3); spikes are throwaway and not held to the testing posture.
- Writes the contracts it provides into `contracts/` first (project rule; `contract-summary.md` names the owner of each).
- Testing posture: failing tests first for domain logic and critical behaviors; adapters and UI test-after; JaCoCo floors 80% domain and 70% per service; ArchUnit rules; WireMock for providers; Testcontainers, never in-memory substitutes.
- Definition of done (`docs/07`): code reviewed in a pull request, tests passing, coverage floors met, contract updated, service README updated, runs with `docker compose up`.
- Merged into `main` as one squash commit on a `feat/...` branch.

## Sequence

| Order | Bolt | Unit | Phase | Size | Walking skeleton |
| --- | --- | --- | --- | --- | --- |
| 1 | B1 | U1 u1-walking-skeleton | 0 | L | Yes |
| 2 | B2 | U2 u2-search-service | 1 | L | |
| 3 | B3 | U3 u3-provider-ignav | 1 | M | |
| 4 | B4 | U4 u4-search-ui | 1 | M | |
| 5 | B5 | U7 u7-multi-provider-search | 2 | L | |
| 6 | B6 | U6 u6-skyroute-air-search | 2 | M | |
| 7 | B7 | U5 u5-provider-serpapi | 2 | M | |
| 8 | B8 | U8 u8-comparison-ui | 2 | L | |
| 9 | B9 | U9 u9-skyroute-air-inventory | 3 | L | |
| 10 | B10 | U10 u10-payment-service | 3 | M | |
| 11 | B11 | U11 u11-booking-service | 3 | XL | |
| 12 | B12 | U12 u12-booking-ui | 3 | XL | |

Phase gates: B2 starts after the phase 0 demo and review; B5 after the phase 1 demo; B9 after the phase 2 demo (team practices, Way of Working).

```mermaid
flowchart LR
  B1[B1 U1 skeleton] --> B2[B2 U2 search]
  B2 --> B3[B3 U3 Ignav] --> B4[B4 U4 search UI]
  B4 --> B5[B5 U7 fan-out] --> B6[B6 U6 SkyRoute Air search] --> B7[B7 U5 SerpApi] --> B8[B8 U8 comparison UI]
  B8 --> B9[B9 U9 inventory] --> B10[B10 U10 payment] --> B11[B11 U11 booking] --> B12[B12 U12 booking UI]
```

Text fallback: B1, B2, B3, B4, B5, B6, B7, B8, B9, B10, B11, B12 in that order.

## Bolts

### B1 - U1 u1-walking-skeleton (phase 0, walking skeleton)

- **Proves**: Angular shell, `api-gateway`, a stub `search-service` endpoint and a stub `provider-ignav` adapter backed by WireMock run end to end on Docker Compose, with one correlation ID visible across the trace in Jaeger (team practices, Walking Skeleton).
- **Spikes**: Compose profiles, Spring Cloud Gateway routing and correlation filter, OpenTelemetry to Jaeger, Angular standalone shell with Material 3.
- **Done when**: `docker compose up` (infrastructure plus `--profile apps`) starts the stack; a search from the browser returns the stub offer; Jaeger shows one trace through gateway, search and adapter; CI workflows for the skeleton services and `ci-frontend` pass; Playwright smoke test green; skeleton checkpoint approved.
- **Confidence hypothesis**: the monorepo layout, service template, gateway and tracing hold together; later Units only add behavior.
- **Demo**: search form submits, stub result shows, the trace appears in Jaeger.
- **Stories**: US1.1 to US1.4 (F0-1 to F0-6).

### B2 - U2 u2-search-service (phase 1)

- **Spikes**: Resilience4j time limiter, Redis cache with TTL, quota counters.
- **Done when**: C1 (`/airports`, `/searches`, `/offers/{id}`) and C2 search operations published; airport suggestions from the open dataset; per-provider cache and quota (ADR-002); exchange-rate file C7 mounted; unit and Testcontainers tests green; replaces the skeleton stub.
- **Confidence hypothesis**: the common offer model and quota logic work before any real provider is attached.
- **Demo**: search against a WireMock provider returns offers; repeating it returns `fromCache`.
- **Stories**: US2.1, US2.2, US2.5, US2.6, US2.7 (part).

### B3 - U3 u3-provider-ignav (phase 1)

- **Spikes**: Ignav response mapping, WireMock recordings.
- **Done when**: C2 search and re-check implemented for Ignav; contract tests against C2; WireMock tests for success, error and timeout; API key from an environment variable only.
- **Confidence hypothesis**: a real provider maps cleanly onto the common model within its budget of 12.3 s (corrected 2026-12-22).
- **Demo**: search BOG to MAD with real Ignav prices (pending if the key is not available, Q4).
- **Stories**: US2.4.

### B4 - U4 u4-search-ui (phase 1)

- **Spikes**: Angular signals for form state, Vitest with Angular Testing Library, Playwright against Compose.
- **Done when**: search form (S1) and results list (S2) per the refined mockups; "Book on" opens the provider link; axe check in CI; Playwright search test green.
- **Confidence hypothesis**: the phase 1 demo works for a real user in the browser.
- **Demo (phase 1)**: search BOG to MAD and see real prices.
- **Stories**: US2.3.

### B5 - U7 u7-multi-provider-search (phase 2, risk first)

- **Spikes**: parallel fan-out inside the gateway limit of 13.5 s (corrected 2026-12-22), per-provider circuit breakers, itinerary fingerprint deduplication.
- **Done when**: fan-out across three providers, with WireMock stand-ins for SerpApi and SkyRoute Air until B6 and B7 land; partial results (`PARTIAL`, provider statuses); deduplication and `alsoAvailableAt`; cheapest, fastest and best tags; the phase-2 fields of C1 filled; partial-result tests green; calls already used (F2-10) and the whole search time at the gateway (F2-11) built; the k6 load test passes (added 2026-12-28, U7 Functional Design Q2 to Q8).
- **Confidence hypothesis**: the riskiest search behavior (deadline, failure isolation, deduplication) holds before more providers are attached.
- **Demo**: one stubbed provider times out and the search still answers within the gateway's 13.5 s (corrected 2026-12-22).
- **Stories**: US3.1 to US3.5, US3.11, US2.7 (rest).

### B6 - U6 u6-skyroute-air-search (phase 2)

- **Spikes**: seeded routes and generated flights with Flyway, dynamic pricing.
- **Done when**: SkyRoute Air answers C2 search and re-check from its own database; chaos mode for failure tests; offers flow through the fan-out.
- **Confidence hypothesis**: the simulated airline behaves like a provider and is ready to grow seat inventory in B9.
- **Demo**: SkyRoute Air offers appear beside Ignav offers.
- **Stories**: US3.10.

### B7 - U5 u5-provider-serpapi (phase 2)

- **Spikes**: SerpApi Google Flights mapping, monthly quota cut-off.
- **Done when**: C2 search implemented for SerpApi; WireMock tests; quota cut-off shown as `SKIPPED_QUOTA`.
- **Confidence hypothesis**: a third provider plugs in with no change to search-service.
- **Demo**: three providers in one search (real SerpApi pending if the key is not available, Q4).
- **Stories**: contributes to US3.1.

### B8 - U8 u8-comparison-ui (phase 2)

- **Done when**: filters, sorting, comparison on each card, provider status panel (S2 phase 2 states); axe and Playwright comparison test green. "Select seat" is shown disabled until B12 builds S3 (units review R-08).
- **Confidence hypothesis**: the comparison is understandable when a provider is missing.
- **Demo (phase 2)**: the same route compared across 3 providers; one provider is stopped and search still works.
- **Stories**: US3.6 to US3.9.

### B9 - U9 u9-skyroute-air-inventory (phase 3, risk first)

- **Spikes**: single conditional seat update, Testcontainers concurrency test, hold expiry.
- **Done when**: seat map C3; holds, release and ticketing (C2 hold operations) with `heldUntil` at 10 min 30 s (ADR-003); the mandatory 50-thread test proves exactly one winner; gateway route for the seat map.
- **Confidence hypothesis**: seat concurrency, the hardest correctness rule of the project, holds under load.
- **Demo**: two sessions try the same seat; one gets it, the other gets a conflict.
- **Stories**: US4.2, US4.3.

### B10 - U10 u10-payment-service (phase 3)

- **Spikes**: idempotency records keyed by `Idempotency-Key` with body hash.
- **Done when**: C5 authorize, read and refund; test cards (approve, decline, timeout); only last four digits and brand stored; idempotency tests with the same key.
- **Confidence hypothesis**: payments are safe to retry before the saga depends on them.
- **Demo**: the same payment request twice creates one payment.
- **Stories**: US4.5, US4.7.

### B11 - U11 u11-booking-service (phase 3)

- **Spikes**: orchestrated saga and state machine, transactional outbox to SNS on LocalStack, Keycloak realm and JWT validation.
- **Done when**: C4 booking API; saga over C2 holds and C5 payments with the Q4 ticketing retry and refund; expiry job; outbox publishing C6 events; My bookings, cancel, delete my data; JWT and ownership tests; idempotency tests; k6 seat-hold load test against the p95 target.
- **Confidence hypothesis**: the booking saga stays consistent through declines, timeouts, expiry and ticketing failure.
- **Demo**: a booking reaches `CONFIRMED` with a PNR; a cancelled one releases its seat.
- **Stories**: US4.4, US4.6, US4.8 to US4.12, US4.14.

### B12 - U12 u12-booking-ui (phase 3)

- **Spikes**: Authorization Code with PKCE in Angular, hold countdown, live regions.
- **Done when**: offer details and seat map (S3), passengers (S4), checkout with countdown (S5), confirmation (S6), My bookings (S7), sign-in and sign-up; "Select seat" in S2 enabled; Playwright full booking flow and axe green.
- **Confidence hypothesis**: a traveler can complete a booking end to end in the browser.
- **Demo (phase 3)**: book a seat, try the same seat from another session and receive a conflict.
- **Stories**: US4.1, US4.13.
