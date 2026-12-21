<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T13:30:00Z — Results arrive in one answer within the 4 s deadline (D1), so the results page shows skeletons and the 2-second "Still waiting" line rather than provider-by-provider loading; streaming stays in phase 4.
- 2026-12-21T13:30:00Z — The contact email moved from per passenger (rough wireframe) to once per booking, following FR14.1.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T13:30:00Z — Added a currency select to the search form (US2.5) and a price-change dialog at hold time (D6); neither was drawn in the rough wireframes.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-21T13:30:00Z — Seat hold treated as an essential WCAG 2.2.1 time limit (Q3) instead of offering an extension, to keep FR10.4 unchanged; mitigated by the visible countdown and kept data.
- 2026-12-21T13:30:00Z — Light and dark themes (Q1) double the contrast checks; axe runs in both color schemes.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-21T13:30:00Z — API answer to a cancel attempted during payment is left to Functional Design (story review R-01, accepted as risk).
