<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-22T21:03:01Z - Refused fields travel inside the running app instead of the history entry: nothing is left after a reload.
- 2026-12-22T21:03:01Z - The one-year cache pattern of the design did not match the file names Angular makes; it was widened.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-22T21:03:01Z - Browser tests fail on any console error, so a real 400 and a blocked script are not tried in the browser.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-22T21:03:01Z - The gateway log can hold typed airport text when a route fails; the requirement covers traces only.
