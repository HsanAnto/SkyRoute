# Scope Document - SkyRoute MVP

Upstream inputs: `ideation/intent-capture/intent-statement.md` (intent statement), `ideation/feasibility/feasibility-assessment.md` (feasibility assessment), `ideation/feasibility/constraint-register.md` (constraint register). Answers: `ideation/scope-definition/scope-definition-questions.md` (Q1 to Q5).

## Scope Statement

This intent delivers phases 0 to 3 of `docs/07-backlog.md`: a foundation that runs end to end locally, flight search with one real provider, comparison across three providers, and full booking on the simulated airline SkyRoute Air. Each phase ends with a working demo of a usable product, backend and frontend together.

## In Scope

| Capability | Backlog items | Priority |
| --- | --- | --- |
| Repository foundation, local environment, service template, gateway, frontend shell, CI with secret scanning; walking skeleton running end to end | F0-1 to F0-6 | Must |
| Search with one real provider: search endpoint and common offer model, airport suggestions, Ignav adapter, per-provider cache and quota counter, search form, results list, "Book on..." link | F1-1 to F1-7 | Must (static airport list is a trim candidate for F1-2) |
| Comparison across providers: simulated airline with inventory and pricing, SerpApi adapter with quota cut-off, parallel fan-out with timeouts, retry and circuit breaker, de-duplication, Cheapest / Fastest / Best tags, chaos mode, filters and sorting, "available on N sites", provider status | F2-1 to F2-9 | Must (the "Best" tag and secondary filters are trim candidates; chaos mode and provider status are protected) |
| Duration filter, added to the filters | F2-7 (extended) | Could (trim candidate) |
| Booking on SkyRoute Air: sign-in and sign-up, JWT validation at the gateway, seat map, seat hold with expiration, confirmation with PNR, release, 50-thread seat test, booking state machine with idempotency, saga and expiration job, simulated payments, transactional outbox, offer details, checkout with hold countdown, confirmation page, "My bookings" with cancellation, end-to-end test | F3-1 to F3-11 | Must (Playwright limited to the main booking flow is a trim candidate; the 50-thread test, idempotency and the outbox are protected) |
| One SNS topic for booking events on LocalStack, which the phase 3 outbox publishes to | Part of F4-1, pulled into phase 3 | Must |
| Delete-my-data endpoint for bookings | Phase 3 | Could (trim candidate) |
| Learning plan in every phase: a note in `docs/learning/` and a spike per new concept, before production code | All phases | Must |
| One documentation update at the end of Inception, before any code: Ignav lifetime quota (`docs/03-providers.md`), new phase estimates and the learning plan (`docs/07-backlog.md`), 3 providers in the speed criterion and the Administrator after the MVP (`docs/01-vision-and-scope.md`), `docs/learning/` in the layout (`docs/09-conventions.md`), and any further Inception decisions | Inception exit | Must |

F0-7 (AI-assisted development setup) is already done.

## Out of Scope

| Item | Why |
| --- | --- |
| Phase 4: SQS queues, consumers and dead-letter queues; notification service and emails; Duffel adapter and orders; price alerts; the Sandbox label; server-sent events | Excluded by the intent statement; only the booking-events SNS topic is pulled forward |
| Phase 5: AWS deployment, Terraform, the deployment pipeline, cloud observability, budgets | Excluded by the intent statement |
| Provider administration dashboard | After the MVP (intent statement) |
| Real ticket sales and real payments; hotels, car rentals and other travel products; native mobile apps; loyalty programs, real ticket changes and refunds | Product exclusions in the intent statement |
| Paid provider usage | Zero spend (constraint register C-F1) |

## Sequencing

- **Order**: dependency-first by phase: 0, 1, 2, 3. Phase 0 is the walking skeleton.
- **Phase boundary**: a phase's production code starts only after the previous phase's demo works and its review is done. Spikes and learning notes for the next phase may start earlier.
- **Inside a phase**: the spike for each new concept comes before the production code that uses it.

## Schedule and Trim Rule

| Phase | Estimate | Demo |
| --- | --- | --- |
| 0 | 1.5 weeks | `docker compose up` starts the stack; the Angular page reaches search-service through the api-gateway (provider-ignav on WireMock); one correlation ID visible end to end in Jaeger; CI green on GitHub |
| 1 | 2.5 weeks | Search BOG to MAD and see real prices |
| 2 | 3 weeks | The same route compared across 3 providers; one provider stopped and search still works |
| 3 | 4.5 weeks | Book a seat; the same seat from another session gets a conflict |
| **Total** | **11.5 weeks** | |

No hard dates. A phase runs over when it passes its estimate by more than one week; you then decide what to trim at that phase's review, choosing only from the trim candidates above.

## Value Stream Map

```mermaid
flowchart LR
  P0["Phase 0: foundation and walking skeleton"] --> P1["Phase 1: search real prices (Ignav)"]
  P1 --> P2["Phase 2: compare 3 providers, survive a provider failure"]
  P2 --> P3["Phase 3: book a seat on SkyRoute Air"]
  P1 -.-> V1(["Traveler sees real fares and can buy on the provider site"])
  P2 -.-> V2(["Traveler sees the best price across providers, even when one is down"])
  P3 -.-> V3(["Registered traveler books, pays (simulated), and manages bookings"])
```

<!-- Text fallback: Phase 0 leads to phase 1, then phase 2, then phase 3. Phase 1 delivers real fares with a link to buy; phase 2 delivers the best price across providers even when one is down; phase 3 delivers booking, simulated payment and booking management for registered travelers. -->

## Assumptions & Open Questions

None.
