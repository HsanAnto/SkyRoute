# Risk and Sequencing Rationale - SkyRoute MVP

A Bolt is one build pass over one Unit of Work that ends in something that runs and is checked. The walking skeleton is the thinnest end-to-end slice of the system, built first to prove the parts connect.

Inputs: `bolt-plan.md`, `inception/units-generation/unit-of-work-dependency.md`, `inception/contract-design/contract-summary.md`, team practices, answers Q1 to Q4.

## Heuristics used

1. **Walking skeleton first** (Cockburn, Crystal Clear): B1 is U1, the first Unit of the dependency graph and the only Unit with no incoming edge besides U10's single edge to it.
2. **Phase gates** (team practice): phases 0, 1, 2, 3 in order; each phase demo and review before the next phase's production code. This decides the order between phases, so no scoring model is used across them.
3. **Risk first inside each phase** (Boehm, spiral model; Q1): the Unit with the most uncertainty goes first so later Units build on a proven base.

WSJF (value plus urgency plus risk reduction, divided by size) was offered and not chosen.

## Order inside each phase

| Phase | Order | Why |
| --- | --- | --- |
| 0 | U1 | Only Unit |
| 1 | U2, U3, U4 | U2 is forced first by the graph. U3 next: the first real provider is the biggest unknown (mapping, latency, quota). U4 last: lowest risk, needs C1 only. |
| 2 | U7, U6, U5, U8 | U7 first: deadline, circuit breakers, deduplication and partial results are the riskiest search behavior; built against WireMock stand-ins. U6 next: a new service with its own database that B9 extends. U5: another adapter of a known kind. U8 last: needs U7's fields. |
| 3 | U9, U10, U11, U12 | U9 first: seat concurrency is the hardest correctness rule (50-thread test). U10: small and needed by the saga. U11: the saga needs U9 and U10. U12 last: needs U11. |

## Deviation from the dependency graph

None. Every Bolt starts after all the Units it depends on (checked against the edge list in `unit-of-work-dependency.md`): U3, U4, U5, U6, U7 after U2; U8 after U4 and U7; U9 after U6; U10 after U1; U11 after U9 and U10; U12 after U8, U9 and U11. U10 could start earlier by the graph but waits for phase 3 by the phase-gate practice.

## Risk register

| Risk | Likelihood | Impact | Mitigation | Bolt |
| --- | --- | --- | --- | --- |
| Learning curve of the full stack slows phase 0 | High | Medium | Spikes and `docs/learning/` notes at the start of each Bolt (Q3); skeleton kept thin | B1 |
| Ignav or SerpApi key, quota or response format differs from expectations | Medium | Medium | WireMock first; Bolt done with tests green; real demo pending (Q4); lifetime quota guarded in U2 | B3, B7 |
| Fan-out deadline and circuit breakers misbehave under partial failure | Medium | High | Built first in phase 2 (B5) with stubbed failures; chaos mode in B6 | B5, B6 |
| Seat double-booking under concurrency | Medium | Critical | Single conditional update; mandatory 50-thread Testcontainers test before the saga is built | B9 |
| Saga inconsistency (decline, timeout, expiry, ticketing failure) | Medium | High | Tests first for each path; idempotent payments in B10 before B11; outbox | B10, B11 |
| Open contract findings (JWT trust model, timed-out payment settlement, price baseline, typed shapes, cancel key) accepted at Contract Design | High | Medium | Resolved in each owning Unit's Functional Design before its code: U11 for R-01, R-02, R-03, R-05; U2 and U9 for R-04 and R-06 | B2, B9, B11 |
| U11 and U12 are XL | High | Medium | Review in several pull requests inside the Bolt; split if Functional Design shows two concerns (units review R-02) | B11, B12 |
| Shared files edited by several Units (Compose, gateway routes, frontend routes, realm) | Medium | Low | Serial build: one Unit at a time, so no concurrent edits | All |
| Hold timing margin for ticketing near `heldUntil` | Low | Medium | Behavior defined (TICKETING_FAILED with refund); revisited in U11 Functional Design | B11 |
