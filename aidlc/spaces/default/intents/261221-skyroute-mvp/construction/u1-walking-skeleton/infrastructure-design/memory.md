<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
<!-- example: 2026-05-29T10:14:32Z — chose REST over GraphQL; the consuming team only needs CRUD, revisit if subscriptions land -->
- 2026-12-21T17:45:00Z - NFR Design review Major 1 (timeouts) resolved by total-time limits 2/3/4/10 s, each tested in its own component (Q1); supersedes the connect plus read values in performance-design.md.
- 2026-12-21T17:45:00Z - NFR Design review Major 2 (gateway error answer) resolved by Q2: 504 /problems/upstream-timeout and 503 /problems/service-unavailable, both owned by the gateway, with correlation and CORS headers. Refines NFR13.6.
- 2026-12-21T17:45:00Z - Ports taken from docs/02-architecture.md; developer UIs (Jaeger, Prometheus, Grafana, Keycloak, Mailpit) published on 127.0.0.1, which extends the shorter list in security-requirements.md (review minor).

## Deviations
<!-- example: 2026-05-29T10:14:32Z — skipped the optional caching layer the stage prose suggested; the dataset is small enough that it adds risk -->
- 2026-12-21T17:45:00Z - The owner chose two status codes (504 timeout, 503 unreachable) instead of one; two new problem types join the docs/04 update list together with the C8 change for lowercase correlation IDs.

## Tradeoffs
<!-- example: 2026-05-29T10:14:32Z — picked TDD over BDD this run; the team is unit-first and the domain is well-understood -->
- 2026-12-21T17:45:00Z - e2e.yml runs verify.sh in CI from phase 0 (Q3); costs about 10 minutes per pull request but proves the skeleton on every change.
- 2026-12-21T17:45:00Z - Keycloak kept at 768 MB with a 120 s start period; if verify.sh shows it near the limit, the limit is raised within the 8,192 MB ceiling.

## Open questions
<!-- example: 2026-05-29T10:14:32Z — confirm the retention window with compliance before the next stage hardens the schema -->
