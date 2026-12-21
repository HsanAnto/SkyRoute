# Practices Discovery - Questions

Inputs read: the lead draft (`team-practices.md`, `discovered-rules.md`, `evidence.md`), `aidlc/spaces/default/memory/project.md` (already affirmed practices), `aidlc/spaces/default/memory/org.md` (suggested defaults), `docs/06`, `docs/07`, `docs/08`, `docs/09`. Only the points those leave open are asked.

## Q1. [Release engineer] Way of working

Already settled by your project rules: protected `main`, short-lived `feat/`, `fix/`, `docs/`, `chore/` branches, Conventional Commits, small pull requests that state what was AI-generated and how it was checked, `vX.Y.Z` tags, the phase-boundary and spike-first rules. As the only developer you review your own pull requests (full diff read plus green CI). How are pull requests merged?

A. Squash: each pull request lands on `main` as one Conventional Commit
B. Merge commit: keep every branch commit plus a merge commit
C. Rebase: replay the branch commits onto `main`
D. Not yet defined
X. Other (please specify)

[Answer]: A. Squash: each pull request lands on `main` as one Conventional Commit

## Q2. [Release engineer] Build a thin end-to-end slice first? A walking skeleton is a minimal version that runs the whole way through, built first to prove the pieces connect before the real features go in.

Your project rules say the skeleton is the frontend, `api-gateway`, `search-service` and `provider-ignav` (WireMock in tests) with the correlation ID in the trace. The backlog puts `search-service` and `provider-ignav` in phase 1. How does that fit?

A. Yes, in phase 0: phase 0 includes a stub `search-service` endpoint and a stub `provider-ignav` (WireMock only); phase 1 makes them real
B. Yes, but the skeleton ends with phase 1: phase 0 stops at the gateway and phase 1 completes the slice
C. Yes, as in A, and every later phase also starts with its own thin end-to-end slice before filling in features
D. No skeleton
X. Other (please specify)

[Answer]: A. Yes, in phase 0: phase 0 includes a stub `search-service` endpoint and a stub `provider-ignav` (WireMock only); phase 1 makes them real

## Q3. [Quality engineer] When tests are written

A. Test-after everywhere: build a layer, then write and run its tests
B. Mixed: test-first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results); test-after for adapters and the frontend
C. Test-first (TDD) everywhere
D. Behavior scenarios (Given/When/Then) first for each story, unit tests after
X. Other (please specify)

[Answer]: B. Mixed: test-first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results); test-after for adapters and the frontend

## Q4. [Quality engineer] Coverage floor

Your rules set at least 80% for the domain layer. The default for this kind of plan is also an 80% line-coverage floor. What does the floor measure?

A. Domain layer only: 80%
B. Domain layer 80%, and each service as a whole 80%
C. Domain layer 80%, and each service as a whole 70%
D. Not yet defined
X. Other (please specify)

[Answer]: C. Domain layer 80%, and each service as a whole 70%

## Q5. [Quality engineer] Frontend and end-to-end tests

A. Vitest with Angular Testing Library; axe in CI for accessibility; Playwright grows with each phase (search in phase 1, comparison in phase 2, booking in phase 3), run against the Compose stack on pull requests
B. Same tools, but Playwright only in phase 3 (main booking flow)
C. Jest instead of Vitest; otherwise as A
D. Not yet defined
X. Other (please specify)

[Answer]: A. Vitest with Angular Testing Library; axe in CI for accessibility; Playwright grows with each phase (search in phase 1, comparison in phase 2, booking in phase 3), run against the Compose stack on pull requests

## Q6. [Quality engineer] Load tests and static analysis

The 5-second search target is measured at the 95th percentile. Static analysis is SonarQube or SonarCloud.

A. k6 for load tests: search in phase 2 (with one provider failing), seat hold in phase 3; SonarCloud (free for public repositories) in CI
B. k6 as in A; no hosted static analysis in this intent (Spotless, ESLint and the compiler's warnings only)
C. Load tests deferred to after the MVP; SonarCloud in CI
D. Not yet defined
X. Other (please specify)

[Answer]: A. k6 for load tests: search in phase 2 (with one provider failing), seat hold in phase 3; SonarCloud (free for public repositories) in CI

## Q7. [Release engineer] Deployment, rollback and database changes

In this intent everything runs locally on Docker Compose; AWS is phase 5. Suggested: roll back by reverting the merge on `main` and restarting the stack; database changes only move forward and stay compatible with the previous version (add first, remove in a later change).

A. Agree with both
B. Local only, but database changes may be breaking while there is no shared environment (reset the database instead)
C. Not yet defined
X. Other (please specify)

[Answer]: A. Agree with both

## Q8. [Developer] Java formatting style

A. Google Java Format (2-space indent)
B. Palantir Java Format (4-space indent, longer lines)
C. Not yet defined
X. Other (please specify)

[Answer]: B. Palantir Java Format (4-space indent, longer lines)

## Consolidated Summary Confirmation

- Way of working as in your project rules; pull requests are squash-merged, so each lands on `main` as one Conventional Commit. You review your own pull requests (full diff plus green CI).
- Walking skeleton: yes, in phase 0. Phase 0 includes a stub `search-service` endpoint and a WireMock-only `provider-ignav`, so the frontend, gateway, search and one adapter run end to end with the correlation ID in Jaeger; phase 1 makes them real.
- Tests: test-first for domain logic and the critical behaviors (seat concurrency, idempotency, outbox, partial results); test-after for adapters and the frontend.
- Coverage: domain layer at least 80%, each service as a whole at least 70%.
- Frontend: Vitest with Angular Testing Library; axe in CI; Playwright grows with each phase (search, comparison, booking) and runs against the Compose stack on pull requests.
- k6 load tests: search in phase 2 with one provider failing, seat hold in phase 3. SonarCloud in CI.
- Deployment: local Docker Compose only in this intent; roll back by reverting the merge and restarting the stack; database changes move forward only and stay compatible with the previous version.
- Java formatted with Palantir Java Format under Spotless.
- No new hard rules beyond the ones already in your project rules.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
