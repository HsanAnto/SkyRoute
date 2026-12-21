# ADR 0009 - Public seat map routed directly to skyroute-air

**Status:** Accepted
**Date:** 2026-12-21

## Context
Travelers see the seat map before they sign in. Holds and bookings must go through `booking-service`, which runs the saga ([ADR 0006](0006-orchestrated-saga.md)), and the provider adapters and the simulated airline are otherwise internal.

## Decision
`api-gateway` routes `GET /api/v1/flights/{flightId}/seats` to `skyroute-air` as a public, read-only route. Every other `skyroute-air` operation (search, hold, release, ticket) stays internal and is not routed by the gateway.

## Consequences
- Positive: no pass-through code in `booking-service`, and the seat map stays available when `booking-service` is down.
- Negative: the seat-map answer of `skyroute-air` becomes part of the public API, so its contract is versioned under `/api/v1` and kept in `contracts/`.
- Security: the route accepts `GET` only; the gateway rejects other methods on it, and rate limiting applies as for search.

## Alternatives rejected
- `booking-service` exposes the seat map: one fewer public route into the airline, at the cost of a pass-through endpoint and of making a public read depend on the booking service.
