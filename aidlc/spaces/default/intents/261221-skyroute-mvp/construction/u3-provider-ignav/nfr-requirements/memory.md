<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-22T13:27:22Z - The Unit covers three services: the adapter, search-service (links) and api-gateway (route limit from 4 s to 5 s).

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-22T13:27:22Z - The Functional Design was corrected after its review, as the owner chose in Q3: two more documents to correct, and the answer of a press that waits for one that could not start.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-22T13:27:22Z - The owner chose 1 s more for Ignav over a wider margin to the 5 s target of NFR1.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-22T13:27:22Z - Real latency, token length and itinerary count are measured only in the pending real-key demo.
