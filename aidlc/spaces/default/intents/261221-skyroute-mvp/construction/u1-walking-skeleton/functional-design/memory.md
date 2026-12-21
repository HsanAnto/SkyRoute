<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T14:40:00Z - Stub behavior, error text, CORS, heap cap and profiles were settled by the stories, C1, C2 and the S0 mockup, so only trace start, correlation ID trust and the phase-0 header were asked.
- 2026-12-21T14:40:00Z - The trace check of AC1.3.2 needs the observability profile on, because AC1.1.2 keeps Jaeger and the Collector out of the default stack.

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T14:40:00Z - Adds an OpenTelemetry Collector container (Q1). It belongs to OpenTelemetry, which is in the Tech Stack, so no new ADR is assumed; flagged for the reviewer and the docs/08 update.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-21T14:40:00Z - Browser-started trace adds a frontend SDK and a Collector in exchange for a trace that really covers the frontend call.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
