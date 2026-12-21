# Units Generation - Questions

Inputs read: `inception/domain-design/components.md` (8 components) and `decisions.md` (ADR-001 to ADR-006), `inception/requirements-analysis/requirements.md`, `inception/user-stories/stories.md` (36 stories in 4 phase groups), `inception/refined-mockups/mockups.md` and `interaction-spec.md` (screens S0 to S7), and team practices (walking skeleton in phase 0 as the first Unit; phases 0, 1, 2, 3 in order; one concern per pull request).

Already settled and not asked again: each component is deployed on its own (ADR 0001, ADR-001), so every service runs as its own container in Docker Compose; the first Unit is the phase 0 walking skeleton (frontend shell, `api-gateway`, stub `search-service`, stub `provider-ignav` on WireMock, Compose stack, Jaeger trace); the order of the remaining Units is decided in Delivery Planning, not here.

## Q1. [Architect] How the work is cut into Units

A. By phase and service, about 11 Units: the skeleton; phase 1 search backend (search-service and provider-ignav) and search UI; phase 2 provider-serpapi, SkyRoute Air schedules and pricing, multi-provider search backend, and comparison UI; phase 3 SkyRoute Air seats and holds, payment-service, booking-service, and booking UI. Each Unit is small enough for one build pass; UI and backend of a phase can be built side by side once their contracts exist
B. By phase, as 4 vertical slices: skeleton, search, comparison, booking. Fewest Units, but phase 2 and phase 3 Units are very large (phase 3 alone is about 4.5 weeks of work)
C. By phase, backend and UI split, 7 Units: skeleton, then a backend Unit and a UI Unit for each of phases 1 to 3
D. Not yet defined
X. Other (please specify)

[Answer]: A. By phase and service, about 11 Units: the skeleton; phase 1 search backend (search-service and provider-ignav) and search UI; phase 2 provider-serpapi, SkyRoute Air schedules and pricing, multi-provider search backend, and comparison UI; phase 3 SkyRoute Air seats and holds, payment-service, booking-service, and booking UI. Each Unit is small enough for one build pass; UI and backend of a phase can be built side by side once their contracts exist

## Q2. [Architect] Where the API and event contracts are built

A. Inside each Unit: Contract Design (the next stage) fixes every contract before Construction, and each Unit writes its contract files in `contracts/` first, before its code (project rule). No separate contract Unit
B. One `spec` Unit per phase that writes all of that phase's contract files, which the phase's other Units depend on
C. Not yet defined
X. Other (please specify)

[Answer]: A. Inside each Unit: Contract Design (the next stage) fixes every contract before Construction, and each Unit writes its contract files in `contracts/` first, before its code (project rule). No separate contract Unit

## Ambiguity check

- Q1 + Q2: with contracts written inside the Unit that provides them, a Unit whose code or tests use another Unit's contract file depends on that Unit. So each UI Unit depends on the backend Unit that owns its API, and "side by side" in Q1 applies only to Units with no contract between them (for example payment-service and SkyRoute Air seats). Recorded in the plan below; no follow-up question needed.
- Q1 said "about 11"; the plan has 12, because SkyRoute Air seats and holds also add the public seat-map route to the gateway and the booking UI needs the Keycloak login theme. No Unit outside the answer was added.

## Consolidated Summary Confirmation

12 Units, one per phase and service, each deployed as its own container (ADR-001):

| Unit | Kind | Phase | Builds | Depends on |
| --- | --- | --- | --- | --- |
| u1-walking-skeleton | (mixed, full matrix) | 0 | Service template, Compose stack, gateway, frontend shell, stub search and stub Ignav, first CI workflows | - |
| u2-search-service | service | 1 | Real search-service: validation, airports, Ignav call, cache, quotas, currency; public search API and internal provider contract | u1 |
| u3-provider-ignav | service | 1 | Real Ignav adapter with WireMock mode and booking links | u2 |
| u4-search-ui | ui | 1 | Screens S1 and basic S2 | u2 |
| u5-provider-serpapi | service | 2 | SerpApi adapter | u2 |
| u6-skyroute-air-search | service | 2 | skyroute-air service: schedules, pricing, provider search, chaos mode | u2 |
| u7-multi-provider-search | service | 2 | search-service: 3-provider fan-out, 4 s deadline, partial results, circuit breakers, grouping, tags, sorting, status, metrics | u2 |
| u8-comparison-ui | ui | 2 | Complete S2: tags, filters, sort, sites list, status strip, partial states | u4, u7 |
| u9-skyroute-air-inventory | service | 3 | Seat maps, all-or-nothing holds, release, ticketing; public seat-map gateway route | u6 |
| u10-payment-service | service | 3 | Test-card payments, idempotency, refunds | u1 |
| u11-booking-service | service | 3 | Booking state machine, saga, idempotency, expiry job, outbox to SNS, My bookings API, JWT routes, Keycloak realm | u9, u10 |
| u12-booking-ui | ui | 3 | Screens S3 to S7, sign-in, Keycloak login theme | u8, u9, u11 |

- Contracts: each Unit writes the contract files it provides in `contracts/` before its code; a Unit that uses another Unit's contract depends on it.
- Every service Unit adds its Compose service, README and `ci-<service>.yml`; UI Units add their Playwright tests (search in phase 1, comparison in phase 2, booking in phase 3).
- The build order of Units is decided in Delivery Planning; this stage only records what depends on what.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
