<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-22T12:57:11Z - Ignav charges booking links as separate requests, against FR4.6 and docs/03; the owner chose a link on request under the same quota.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-22T12:57:11Z - This Unit also changes search-service, because the quota and the stored searches live there.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-22T12:57:11Z - The booking token is a separate C2 field, not the offer ID, because its length is undocumented and it changes between searches.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-22T12:57:11Z - Price per party, token lifetime and latency are undocumented; the real-key demo (WF5) confirms them.
