<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T14:50:00Z - Q2 "for example 10,000" taken as the cap itself; Jaeger memory limited to 512 MB so the cap fits NFR16; confirmed in the summary.
- 2026-12-21T14:50:00Z - The functional design review found S0 could hang and CORS lacked header rules; both are covered here as NFR13.6, NFR13.7 and NFR9.4 to NFR9.8 rather than editing the frozen design.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T14:50:00Z - NFR12 and NFR14 placed under a quality-gates section of reliability-requirements.md because the stage has no quality or accessibility file.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-21T14:50:00Z - A stub service with an empty domain layer is judged on the overall coverage floor only (NFR12.1).

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
