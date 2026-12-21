<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-21T06:00:00Z — Read the offer shape in docs/04-api-contracts.md: round trips are one offer with two slices, so the round-trip card question was settled in Q1 instead of asked.
- 2026-12-21T06:00:00Z — Sign-in at seat confirmation (Q4) implies the seat map can be read without an account; carry this into Requirements Analysis and Contract Design (docs/02 says only bookings, payments and alerts need authentication, so no conflict).
- 2026-12-21T06:00:00Z — Phase 0 frontend is drawn as a shell only (walking skeleton); the phase mapping in wireframes.md follows the backlog phases.
