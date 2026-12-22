<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-22T13:49:24Z - A success status from Ignav marks the call as charged; anything that fails after it keeps the reservation, also the time limit.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-22T13:49:24Z - The requirements and functional rules were corrected with the seven review points, as the owner chose in Q1, plus maximum lengths for airline codes and flight numbers.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-22T13:49:24Z - The check scripts stop when real calls are on instead of switching the stack to the stand-in; the owner preferred that nothing changes by itself.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-22T13:49:24Z - The memory estimate for 20 answers of almost 5 MB is checked only when the measuring script runs.
