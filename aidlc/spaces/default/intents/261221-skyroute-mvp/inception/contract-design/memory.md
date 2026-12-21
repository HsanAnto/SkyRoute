<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T14:05:00Z - Treated docs/04 as the first version and asked only what it left open or what later stages changed (offer reload, search v1 growth, cancel while paying, ticketing failure). Mechanisms, conventions and timeouts were taken from docs/02, docs/04 and the ADRs without asking.
- 2026-12-21T14:05:00Z - Q4 "short backoff" made concrete as 1 s then 2 s, 2 s timeout per call, stopping at heldUntil; the person confirmed it in the summary.
- 2026-12-21T14:05:00Z - C2 is owned by U2 (main consumer) although U3, U5, U6 and U9 implement it; hold, release and ticket operations are implemented only by U9.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T14:05:00Z - Dropped from the MVP contracts versus docs/04: payment.* events, POST /offers/{id}/booking-link, GET /internal/v1/health/provider, the sandbox field and the booking document number and phone. Added: price-confirmation (D6), DELETE /me/personal-data (FR15.3), C5 refund, C7 rate file, C8 headers. All listed for the docs/04 update at the end of Inception.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-21T14:05:00Z - A payment approved seconds before heldUntil may leave no time for the ticketing retries (domain review R-01); behavior is defined (TICKETING_FAILED with refund) and revisited in U11 Functional Design.
