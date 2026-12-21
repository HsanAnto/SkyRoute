<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T14:40:00Z - Q3 lowercase: BR2.2 "kept as sent" read as "kept as the same UUID value"; recorded as authoritative in security-design.md and added to the documentation update list.
- 2026-12-21T14:40:00Z - The sensor's derived upstream list missed the observability rows NFR11.4 to NFR11.10 and NFR15.2; added by hand so every detailed requirement has a design.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T14:40:00Z - Correction from the owner: the per-provider circuit breaker and retries arrive in phase 2 (docs/07 F2-3), not phase 1 as the question said.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-21T14:40:00Z - The Collector's browser receiver has no authentication; accepted for a 127.0.0.1-bound local stack with an origin check and 1 MB body cap, revisit before phase 5.
- 2026-12-21T14:40:00Z - Memory ceiling of 8 GB for all limits (5.5 GB used) keeps half of 16 GB for the OS, IDE and browser.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
