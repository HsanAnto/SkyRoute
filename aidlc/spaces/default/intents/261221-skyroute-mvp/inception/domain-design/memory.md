<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T14:00:00Z — The service list in docs/02 already fixes most boundaries (ADR 0001); questions were limited to the four calls it leaves open: quota ownership, hold expiry, seat-map routing, currency conversion.
- 2026-12-21T14:00:00Z — Phase 0 stubs are early versions of SearchService and IgnavAdapter, not separate components.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T14:00:00Z — The person refined the hold-expiry option (Q2) so the seat hold covers the 30 s payment grace; follow-up Q5 chose a fixed 10 min 30 s heldUntil. This supersedes the D2 case "seat taken meanwhile, payment refunded" (ADR-003).

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-21T14:00:00Z — Fixed 10 min 30 s hold over extend-on-payment: an unpaid hold may keep seats 30 s longer if BookingService is down, in exchange for no extra call before each payment.
- 2026-12-21T14:00:00Z — Conversion code exists in two services rather than a shared library, to keep the no-shared-domain-code rule.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-21T14:00:00Z — ADR-003 and ADR-004 are candidate project ADRs for docs/adr at the end-of-Inception documentation update.
