<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->

- 2026-12-28T14:05:00Z — "fast failure" (D1) is read as a failure within 2 s: the Ignav adapter also answers 502 after its own 12 s limit, and a retry then would waste a call
- 2026-12-28T14:05:00Z — grouping uses the carrier and number the ticket is sold under, as C2 and U3 do, although FR5.1 says operating carrier

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->

- 2026-12-28T13:42:00Z — the workflow offered U5 by name; U5, U6 and U10 were set aside so that U7 came next, as the delivery plan says

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

- 2026-12-28T14:05:00Z — the best score compares with the best value of the answer, not with the range, so one very expensive offer does not change the order of the others

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
