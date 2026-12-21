<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T04:50:33Z - treated the affirmed sections of project.md as established facts and org.md only as the fallback; team.md is empty, so this is a first run, not a re-run.
- 2026-12-21T04:50:33Z - read "merged into main through a pull request" in project.md as `Changes reach main: by pull request`.
- 2026-12-21T04:50:33Z - placed the phase-boundary and spike-first rules from the approved scope document under Way of Working as practices, not as new Mandated rules.
- 2026-12-21T04:58:38Z - integration: read the Q3 mixed cadence as Methodology `custom`, with test-first for domain logic and critical behaviors and test-after for adapters and the frontend in one Ordering sentence.
- 2026-12-21T04:58:38Z - integration: read the Q2 answer as limiting the skeleton's pull-forward to the two stubs; phase 1 (F1-1, F1-3) makes them real and no other phase-1 story moves.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T04:50:33Z - did not adopt the org.md deploy-on-merge-to-staging default: phases 0 to 3 have no staging environment; marked it not applicable instead.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-21T04:50:33Z - drafted squash merge (org.md default) over merge commits: one Conventional Commit per PR keeps main linear; left as an interview point.
- 2026-12-21T04:50:33Z - drafted test-after (org.md default) although concurrency, idempotency and outbox tests are natural test-first candidates; left as an interview point.
- 2026-12-21T04:58:38Z - person chose a 70% whole-service coverage floor beside the 80% domain floor, below the org.md mvp 80% line-coverage default; recorded as affirmed and flagged in evidence.md for Build and Test.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
- 2026-12-21T04:50:33Z - walking-skeleton boundary: project.md puts search-service and provider-ignav in the skeleton, the scope says phase 0 is the skeleton, docs/07 puts both in phase 1.
- 2026-12-21T04:50:33Z - coverage floor: domain layer only (project.md) or also 80% line coverage per service (org.md mvp floor).
- 2026-12-21T04:58:38Z - resolved by the interview: skeleton boundary (Q2) and coverage floor (Q4). Still open outside this stage: docs/07 does not list the phase-0 stubs, and docs/06 still names tool alternatives the interview settled.
