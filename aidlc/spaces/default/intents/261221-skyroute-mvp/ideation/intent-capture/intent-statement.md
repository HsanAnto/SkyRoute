# Intent Statement - SkyRoute MVP

## Problem Statement

Travelers who want the best flight price have to check several sites one by one. SkyRoute solves this by querying several flight providers at the same time, presenting their offers in one unified view, and letting the traveler book. [Q1]

It combines two business models: metasearch, which compares real airlines and travel agencies and sends the traveler to the provider to buy, and a booking engine on the simulated airline SkyRoute Air, where the traveler picks a seat, holds it, pays with simulated payment and receives a confirmation. [Q1]

SkyRoute never sells real tickets or processes real payments. [memory:M1] [Q1]

This intent builds the MVP: the foundation, search with one real provider, comparison across several providers, and full booking on SkyRoute Air. [desc]

## Target Customer

| Customer | What they want | How the MVP serves them | Source |
| --- | --- | --- | --- |
| Anonymous traveler | Search flights, compare prices across providers, go to the provider's checkout | Search, airport suggestions, unified and de-duplicated results, filters and sorting, a link to buy on the provider's site | [Q1] |
| Registered traveler | Book on SkyRoute Air and manage bookings | Sign-up and sign-in, seat map, a 10-minute seat hold, simulated payment, confirmation, "My bookings" with cancellation | [Q1] |
| Administrator | Watch provider health and quota usage | Nothing dedicated in this MVP: provider status shown inside search results, plus the local monitoring dashboards | [Q3] |

Price alerts for registered travelers come after this MVP. [Q1]

## Success Metrics

| Metric | Target | How it is shown | Source |
| --- | --- | --- | --- |
| Search speed with partial failure | Search across the three MVP providers answers in under 5 seconds at the 95th percentile, even when one provider fails | Measured with the three MVP providers, one of them failing | [Q2] [Q1] |
| Seat safety | Zero double bookings of the same seat under concurrent load | The 50-thread test against one seat has exactly one winner | [Q1] [Q7] |
| Code quality | At least 80% test coverage of the domain layer of every service | Coverage report per service | [Q1] |
| Phase 0 demo works | `docker compose up` starts the stack, the Angular page reaches search-service through the api-gateway (provider-ignav backed by WireMock), the same correlation ID is visible end to end in Jaeger, and CI runs green on GitHub | End-of-phase demo | [Q8] [Q6] |
| Phase 1 demo works | Searching Bogota (BOG) to Madrid (MAD) shows real prices | End-of-phase demo | [Q1] [Q6] |
| Phase 2 demo works | The same route is compared across providers and search still works with one provider stopped | End-of-phase demo | [Q1] [Q6] |
| Phase 3 demo works | A seat is booked, and the same seat attempted from another session gets a conflict | End-of-phase demo | [Q1] [Q6] |
| Delivered within budget | Phases 0 to 3 in about 8 weeks at 10 to 12 hours per week; a phase counts as running over when it exceeds its estimate by more than one week. Per-phase estimates from `docs/07-backlog.md`: phase 0, 1 week; phase 1, 2 weeks; phase 2, 2 weeks; phase 3, 3 weeks | Phase reviews | [Q1] [Q9] |

The "public demo deployed on AWS" success criterion belongs to a later phase and is not measured in this intent. [Q1]

## Initiative Trigger

SkyRoute is a personal portfolio project. [memory:M1] [Q1]

Its purpose is to show, end to end, a microservices system built with Java and Spring Boot; to solve real distributed-systems problems (parallel calls, partial failures, caching, concurrency, eventual consistency and sagas); to deliver a usable backend and frontend together at the end of every phase; and to follow an AI-assisted development process with explicit human review and documented decisions. [Q1]

## Initial Scope Signal

- Workflow-selected scope: `mvp` (workflow-selected). [scope]

User-confirmed product boundary, as confirmed in the answers: [Q1] [Q7]

- In: phases 0 to 3 of the backlog, delivered in order, with phase 0 first as the walking skeleton: a thin slice that runs end to end locally (frontend, gateway, search and one provider adapter) with the correlation ID visible in the trace. [desc] [memory:M2] [Q1]
- In: one-way and round-trip search with passenger mix and cabin class, airport suggestions, parallel provider queries with partial results when one fails, normalization, de-duplication and price comparison, filters and sorting, redirect to checkout for real providers, full booking on SkyRoute Air, sign-up and sign-in, "My bookings". [Q1]
- Out: phases 4 and 5 (email notifications, Duffel booking, price alerts, cloud deployment and complete CI/CD, provider administration dashboard). [desc] [Q1] [Q3]
- Out: real ticket sales and real payments; hotels, car rentals and other travel products; native mobile apps; loyalty programs, real ticket changes and refunds. [Q1]
- Trimming rule: if a phase runs over (exceeds its estimate by more than one week), scope may be trimmed at that phase's review, and you decide what goes. [Q7] [Q9] [Q5]
- Never trimmed: chaos mode and the provider status indicator (they prove the resilience criterion), the 50-thread seat concurrency test, idempotency, the transactional outbox, and the partial-results behavior. These terms are defined in `docs/05-flows.md` (idempotency, transactional outbox, seat concurrency) and `docs/06-non-functional-requirements.md` (resilience, chaos mode, the 50-thread test). [Q7]
- Trim candidates if needed: the "Best" score tag (Cheapest and Fastest stay), some secondary filters, a static airport list instead of the full open dataset, and end-to-end browser tests limited to the main booking flow. [Q7]

## Assumptions & Open Questions

None.
