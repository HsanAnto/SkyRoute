<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-21T06:30:00Z — Found that docs/05 (declined payment cancels) contradicted the wireframe assumption (retry); asked as RA-Q2; the owner chose 3 attempts, so FR11.1 replaces the docs/05 transition.
- 2026-12-21T06:30:00Z — Folded the wireframe review findings R-01 (unstated choices) and R-02 (payment on cancel) into RA-Q3 and the Assumptions table A2 to A5 instead of reopening the wireframes.
- 2026-12-21T06:30:00Z — RA-Q8 (direct payment call) means docs/05's payment.* events on the bus are phase 4; booking events still use the outbox and the SNS topic (SD-Q2).
- 2026-12-21T06:30:00Z — Open: the 70% whole-service coverage floor sits below the framework's 80% mvp default; flagged in requirements Open Questions for Build and Test.
