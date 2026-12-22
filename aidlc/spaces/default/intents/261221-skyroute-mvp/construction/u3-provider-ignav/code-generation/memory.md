<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->

## Deviations

- 2026-12-22T16:29:36Z - After the review, an adapter answer that starts with success and breaks off stays counted for searches too, which changes a detail of U2.

- 2026-12-22T16:29:36Z - The heap of the adapter is 256 MB and of search-service 224 MB, not 384 MB: heap plus native memory did not fit in 512 MB after many large answers.
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->

## Tradeoffs

- 2026-12-22T16:29:36Z - A 502 that never ends is kept as counted: it may waste one call of the allowance, but never spends one uncounted.
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions

- 2026-12-22T16:29:36Z - The demo with a real key is pending; the gateway still has a 384 MB heap in 512 MB.
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
