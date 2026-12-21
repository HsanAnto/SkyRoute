# ADR 0006 - Orchestrated saga for bookings

**Status:** Accepted
**Date:** 2026-12-20

## Context
A booking spans three services (booking, airline and payment) with no distributed transaction. Options considered: a choreographed saga (each service reacts to events) or an orchestrated saga (one service coordinates the steps).

## Decision
Use an **orchestrated** saga in `booking-service`, with explicit compensations (release the seat when payment fails), idempotency on every step and a transactional outbox for events.

## Consequences
- Positive: the whole flow is readable in one place and is easy to test and explain.
- Positive: explicit states in a state machine.
- Negative: `booking-service` concentrates the coordination logic; it is kept separate from the domain through ports and adapters.
