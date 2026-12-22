<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-22T18:17:34Z - "Change search" and an address that is not valid use the same path: the search page reads the same parameters and marks what is wrong.
- 2026-12-22T18:17:34Z - The page never keeps a booking link; search-service is the one place that knows whether it is still valid.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-22T18:17:34Z - The mockups say "a compact form on top" of the results; the owner chose the filled search page instead (Q1).
- 2026-12-22T18:17:34Z - The approved theme, font and icons were not applied in phase 0, so this Unit applies them.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-22T18:17:34Z - The new tab opens before the link is known, so browsers do not block it; a failed lookup has to close it again (Q2).
- 2026-12-22T18:17:34Z - The page writes its own text for fields the API refuses, because the API texts are for developers.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
