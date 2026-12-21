# Unit Dependencies - SkyRoute MVP

Upstream inputs: `unit-of-work.md` (U1 to U12), `inception/domain-design/components.md` (component calls), `inception/domain-design/decisions.md`, answers Q1 and Q2 in `units-generation-questions.md`.

Rule used (Q2): a Unit depends on another when its code or tests need that Unit's code or contract files. Contracts live in `contracts/` and are written by the Unit that provides them; a Unit that calls an API or implements a contract written by another Unit depends on it. Tests that need another service use WireMock against that contract, so a running instance is never a dependency.

## Edge block

```yaml
units:
  - name: u1-walking-skeleton
    depends_on: []
  - name: u2-search-service
    kind: service
    depends_on: [u1-walking-skeleton]
  - name: u3-provider-ignav
    kind: service
    depends_on: [u2-search-service]
  - name: u4-search-ui
    kind: ui
    depends_on: [u2-search-service]
  - name: u5-provider-serpapi
    kind: service
    depends_on: [u2-search-service]
  - name: u6-skyroute-air-search
    kind: service
    depends_on: [u2-search-service]
  - name: u7-multi-provider-search
    kind: service
    depends_on: [u2-search-service]
  - name: u8-comparison-ui
    kind: ui
    depends_on: [u4-search-ui, u7-multi-provider-search]
  - name: u9-skyroute-air-inventory
    kind: service
    depends_on: [u6-skyroute-air-search]
  - name: u10-payment-service
    kind: service
    depends_on: [u1-walking-skeleton]
  - name: u11-booking-service
    kind: service
    depends_on: [u9-skyroute-air-inventory, u10-payment-service]
  - name: u12-booking-ui
    kind: ui
    depends_on: [u8-comparison-ui, u9-skyroute-air-inventory, u11-booking-service]
```

## Dependency DAG

```mermaid
graph TD
  U1[u1-walking-skeleton] --> U2[u2-search-service]
  U1 --> U10[u10-payment-service]
  U2 --> U3[u3-provider-ignav]
  U2 --> U4[u4-search-ui]
  U2 --> U5[u5-provider-serpapi]
  U2 --> U6[u6-skyroute-air-search]
  U2 --> U7[u7-multi-provider-search]
  U4 --> U8[u8-comparison-ui]
  U7 --> U8
  U6 --> U9[u9-skyroute-air-inventory]
  U9 --> U11[u11-booking-service]
  U10 --> U11
  U8 --> U12[u12-booking-ui]
  U9 --> U12
  U11 --> U12
```

Arrows point from a Unit to the Units that depend on it. Text fallback: U2 and U10 depend on U1; U3, U4, U5, U6 and U7 depend on U2; U8 depends on U4 and U7; U9 depends on U6; U11 depends on U9 and U10; U12 depends on U8, U9 and U11. No cycles.

## Why each edge exists

| Unit | Depends on | Reason |
| --- | --- | --- |
| U2 | U1 | Service template, gateway route, Compose stack, first contracts |
| U3 | U2 | Implements the internal provider contract v1 written by U2 |
| U4 | U2 | Calls the public search and airport APIs written by U2; U1's shell |
| U5 | U2 | Implements the internal provider contract |
| U6 | U2 | Implements the internal provider contract for SkyRoute Air search |
| U7 | U2 | Extends U2's search-service; tests use WireMock for every provider |
| U8 | U4, U7 | Extends U4's results screen; reads the phase-2 answer fields from U7's contract |
| U9 | U6 | Extends U6's skyroute-air service and its database |
| U10 | U1 | Service template only |
| U11 | U9, U10 | Calls U9's hold, release and ticket contract and U10's payment contract |
| U12 | U8, U9, U11 | "Select seat" on U8's cards; U9's public seat-map API; U11's booking and payment APIs |

U4 also builds on U1's frontend shell; that dependency is covered through U2, which depends on U1.

## Integration points

| Between | Kind | Contract (written by) |
| --- | --- | --- |
| Frontend and gateway | REST, public `/api/v1` | Search and airports (U2), seat map (U9), bookings and payments (U11) |
| Search and each provider | REST, internal provider contract | U2 (v1), unchanged by U5, U6 |
| Booking and SkyRoute Air | REST, internal hold, release, re-price, ticket | U9 |
| Booking and payment | REST, internal payment contract | U10 |
| Booking and the booking-events topic | Events (JSON Schema, SNS) | U11 |
| Search and booking | Shared read-only configuration | Fixed exchange-rate file (U2 creates it, U11 reads it) |

## Walking skeleton

U1 is the only Unit with no dependencies, so it comes first in every valid order. It runs on its own: the Compose stack, gateway, frontend shell and the two stubs answer a search end to end with one trace, without any later Unit (team practices, Walking Skeleton). It is verified by that end-to-end run before later Units start.

## Parallel development opportunities

Units with no path between them can be built at the same time. Examples:
- After U2: U3, U4, U5, U6 and U7 are independent of each other.
- U10 is independent of every Unit except U1, so it can be built alongside any phase-1 or phase-2 Unit.
- U9 and U10 are independent of each other.

The team practices add a process rule on top of this graph: a phase's production code starts only after the previous phase's demo works and its review is done. Delivery Planning applies that rule when it chooses the order; it does not change the graph.

## Assumptions & Open Questions

None.
