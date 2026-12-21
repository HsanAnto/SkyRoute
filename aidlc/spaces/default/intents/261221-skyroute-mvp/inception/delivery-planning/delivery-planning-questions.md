# Delivery Planning - Questions

A Bolt is one build pass over one or more Units of Work that ends in something that runs and is checked. This stage chooses the order of the Bolts within what the dependency graph allows.

Inputs read: `inception/units-generation/unit-of-work.md`, `unit-of-work-dependency.md`, `unit-of-work-story-map.md` (12 Units, 15 edges), `inception/contract-design/contract-summary.md` (C1 to C8), `inception/domain-design/components.md`, `inception/requirements-analysis/requirements.md`, `inception/user-stories/stories.md`, `inception/refined-mockups/mockups.md`, `inception/practices-discovery/team-practices.md`, `docs/07-backlog.md`.

Already decided and not asked again:
- The walking skeleton comes first: U1 (phase 0) runs end to end on Docker Compose and is approved before any other Unit (team practices, Walking Skeleton).
- Phases run in order 0, 1, 2, 3; a phase's production code starts only after the previous phase's demo works and its review is done (team practices, Way of Working). This fixes the order between phases, so no formal scoring model across phases is needed.
- One solo developer with AI assistance builds every Bolt; Units are built one after another (`Construction Iteration: unit-major`, `Construction Execution: serial` are already recorded).
- Each new concept gets a `docs/learning/` note and a spike before production code uses it (project correction).

## Q1. [Delivery] Order inside each phase

The phase order is fixed. Inside a phase, the graph allows several orders (phase 2: U5, U6, U7 in any order, then U8; phase 3: U9 and U10 in either order, then U11, then U12).

A. Risk first: the hardest or least known Unit of each phase first (phase 2: U7 multi-provider fan-out, then U6, U5, U8; phase 3: U9 seat holds and the 50-thread test, then U10, U11, U12)
B. Value first: the Unit that makes the phase demo visible soonest (phase 2: U5, U6, U7, U8; phase 3: U9, U10, U11, U12 in graph order)
C. Score with WSJF (value plus urgency plus risk reduction, divided by size) inside each phase
X. Other (please specify)

[Answer]: A. Risk first: the hardest or least known Unit of each phase first (phase 2: U7 multi-provider fan-out, then U6, U5, U8; phase 3: U9 seat holds and the 50-thread test, then U10, U11, U12)

## Q2. [Delivery] Bolt size

A. One Unit per Bolt (12 Bolts); matches how Construction runs, one Unit at a time
B. Bundle small related Units (for example U5 and U6 as one Bolt "two more providers"), keeping XL Units alone
C. Thin slices across Units (for example search UI and service together per story)
X. Other (please specify)

[Answer]: A. One Unit per Bolt (12 Bolts); matches how Construction runs, one Unit at a time

## Q3. [Delivery] Where the learning spikes go

A. Each Bolt starts with the spikes and `docs/learning/` notes for the new concepts it introduces (for example U2 Resilience4j and Redis, U9 conditional seat update, U11 saga and outbox)
B. One spike Bolt at the start of each phase covering all of that phase's new concepts, before its production Bolts
C. Spikes outside the Bolt plan, done whenever needed
X. Other (please specify)

[Answer]: A. Each Bolt starts with the spikes and `docs/learning/` notes for the new concepts it introduces (for example U2 Resilience4j and Redis, U9 conditional seat update, U11 saga and outbox)

## Q4. [Delivery] External dependencies: if a provider API key or quota is not available when its Bolt starts

External items: the Ignav API key and its lifetime quota (U3), the SerpApi key and monthly quota (U5), Keycloak and LocalStack images (local, no account). Automated tests never call real providers, so only the manual demo needs the keys.

A. Build and test against WireMock stubs; the Bolt is done with tests green, and the real-key demo is recorded as pending until the key arrives
B. The Bolt waits until the key is available
C. Swap in the next available provider for the demo
X. Other (please specify)

[Answer]: A. Build and test against WireMock stubs; the Bolt is done with tests green, and the real-key demo is recorded as pending until the key arrives

## Ambiguity check

- Q1 in phase 1: the graph forces U2 first; risk first then puts U3 (the first real provider) before U4. Phase 0 is U1 alone.
- Q1 in phase 2: U7 before U5 and U6 means the three-provider fan-out is first built and tested with WireMock stubs standing in for SerpApi and SkyRoute Air; U6 and U5 then plug into it. No graph edge is broken (U5, U6 and U7 each depend only on U2).
- Q3: a spike does not hold up the Bolt's tests-first ordering; spikes are throwaway and not held to the testing posture (team practices).

## Consolidated Summary Confirmation

| Bolt | Unit | Phase | Opens with spikes on |
| --- | --- | --- | --- |
| B1 (walking skeleton) | U1 u1-walking-skeleton | 0 | Compose, gateway, OpenTelemetry and Jaeger, Angular shell |
| B2 | U2 u2-search-service | 1 | Resilience4j, Redis cache, quotas |
| B3 | U3 u3-provider-ignav | 1 | Ignav API mapping, WireMock |
| B4 | U4 u4-search-ui | 1 | Angular Material 3, signals, Vitest, Playwright |
| B5 | U7 u7-multi-provider-search | 2 | Parallel fan-out, deadline, deduplication |
| B6 | U6 u6-skyroute-air-search | 2 | Seeded schedules, Flyway |
| B7 | U5 u5-provider-serpapi | 2 | SerpApi mapping |
| B8 | U8 u8-comparison-ui | 2 | Comparison and grouping UI |
| B9 | U9 u9-skyroute-air-inventory | 3 | Conditional seat update, Testcontainers concurrency |
| B10 | U10 u10-payment-service | 3 | Idempotency records |
| B11 | U11 u11-booking-service | 3 | Saga, outbox to SNS, Keycloak JWT |
| B12 | U12 u12-booking-ui | 3 | Keycloak login flow, timers, axe |

- Order: phases 0 to 3 in order with each phase demo and review before the next; inside a phase, risk first (Q1).
- One Unit per Bolt (Q2), built one after another by one developer with AI assistance.
- Each Bolt starts with its spikes and `docs/learning/` notes (Q3).
- Provider keys: Bolts finish against WireMock with tests green; a missing key leaves only the real-key demo pending (Q4).
- No deviation from the dependency graph.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
