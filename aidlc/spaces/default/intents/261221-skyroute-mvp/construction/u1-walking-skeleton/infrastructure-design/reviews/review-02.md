## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-21T17:38:24Z
**Iteration:** 2
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/cicd-pipeline.md > Gates (last paragraph) and Workflows table path filters | The text says "a workflow skipped by its path filter counts as passing". On GitHub Actions this is wrong. A workflow that a `paths:` filter stops from starting creates no check run, so a required check of that name stays "Expected - Waiting for status" and blocks the pull request. Only a job skipped by an `if:` condition reports as passing. Every pull request that touches only docs, `aidlc/` or another service (all four `ci-*` workflows and `e2e.yml` carry path filters) would be unmergeable, and the team rule is that every change reaches `main` through a pull request. | Redesign the required-check mechanism. For example, remove the workflow-level `paths:` filters and decide in a first job (such as `dorny/paths-filter`) whether the real jobs run, then require one always-running aggregate job per workflow. Name those exact required check names in the branch protection setting. | Resolved (reviewer) |
| R-02 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/cicd-pipeline.md > Service workflow stages step 4 and Gates (Static analysis) | The SonarCloud gate is not enforceable as written. The step is skipped when `SONAR_TOKEN` is absent, but secrets are also withheld from fork pull requests and from Dependabot pull requests. Those pull requests would silently skip the analysis while the Gates table says it blocks merge. The quality-gate result is also not tied to any named required check. Team Testing Posture requires SonarCloud in CI with no blocking issues. | State how the quality gate becomes a required check once the project exists. Cover pull requests that get no secret: Dependabot secrets, or a documented rule that the skipped analysis is rerun after merge or by a manual trigger. Record the switch-over condition (project created) as an explicit step. | Resolved (reviewer) |
| R-03 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/infrastructure-specification.md > Gateway error answers (new 504 and 503 types); functional-design/functional-spec.md state machine ("Searching to Failed on a 503 or network error") | The infrastructure design adds a gateway `504 /problems/upstream-timeout` and `503 /problems/service-unavailable`. The functional spec's S0 Failed transition names only "503 or network error", and the Failed rule and the contract summary know only the no-provider-available problem. The docs update list covers `docs/04` only. A gateway 504 has no defined frontend behaviour or contract entry. The gateway-error test and the frontend test with a never-answering stub (10 s) are not linked to a contract or a story. | Update the S0 transition and rule to cover any non-200 answer, or at least 503, 504 and a network error. Add the two new problem types to the contract summary and the `contracts/` schema before implementation. Extend the docs update list to the S0 text. | Resolved (reviewer) |
| R-04 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/cicd-pipeline.md > End-to-end workflow step 2 vs monitoring-design.md > Metrics & KPIs | `verify.sh` is said to fail on "any 5xx in the end-to-end run", but its own step stops the adapter and expects a 503. The two statements contradict each other, so the 5xx check has no defined scope. | Scope the 5xx check to the happy-path phase (before the adapter is stopped). Say whether the induced 503 is excluded. | Resolved (reviewer) |
| R-05 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/cicd-pipeline.md > End-to-end workflow (`verify.sh` trace lookup and timing gates) | The Jaeger lookup by `correlation.id` happens right after the search. The Collector batches for 1 s and Jaeger indexing lags, so a single query is nondeterministic. No polling or retry bound is stated. The 180 s core health gate on a cold hosted runner is tight given Keycloak's 120 s start period. | Specify a bounded poll (for example every 2 s for up to 30 s) for the trace lookup. State whether the 180 s and 5 minute timings are enforced in CI or only reported there. | Resolved (reviewer) |
| R-06 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/infrastructure-specification.md > Timeouts and Infrastructure Services (Collector) | The timeouts are declared as total time including connect, and said to replace the NFR design's connect 1 s plus read 3 s. No mechanism is named. Java HTTP clients and the gateway route timeout apply connect and read or response limits separately, not a single total deadline. The Collector is also described with a "Jaeger exporter", which current Collector builds no longer ship; OTLP to Jaeger is the supported path. | Name how each hop enforces the total deadline (per-request deadline, or a connect plus response timeout combination whose sum fits the budget). Say that the Collector exports through OTLP. | Resolved (reviewer) |
| R-07 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/cicd-pipeline.md > Gates (Vulnerabilities) and Frontend workflow stage 3 | Trivy runs only on the images the repository builds. The pinned third-party images (PostgreSQL, Keycloak, LocalStack, Jaeger and others) are not scanned. The frontend coverage report has no floor, while the team practice sets a 70% overall floor per service. | Scan the pinned third-party images, or state that they are excluded and why. State the frontend coverage floor, or record it as not applicable with a reason. | Resolved (reviewer) |
| R-08 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/infrastructure-design/cicd-pipeline.md > Image scanning scope | The weekly `image-scan.yml` is not listed in the Workflows table or covered by the secrets and permissions notes. | List `image-scan.yml` in the Workflows table (schedule trigger, read-only token). | New |

> R-01 Reviewer note: cicd-pipeline.md "How path filters and required checks work together": no trigger-level filters; an always-running `changes` job, conditional work jobs, and a named `result` job per workflow (`gateway-result`, `search-result`, `ignav-result`, `frontend-result`, `e2e-result`, `secret-scan`) as the required checks. A docs-only pull request merges.

> R-02 Reviewer note: "SonarCloud gate": the SonarCloud quality gate check becomes required once the project exists (switch-over condition recorded); `SONAR_TOKEN` is also a Dependabot secret; fork pull requests are stated to stay pending and unmergeable, accepted for a solo repository.

> R-03 Reviewer note: infrastructure-specification.md "Contract and S0 alignment": S0 Failed is read as any non-200, and the frontend test covers both 504 and 503. The C8 contract in `contracts/`, the contract summary and docs/04 are to gain both types and answers before the gateway code is written. This is a stated precondition and not yet done, which is acceptable at design stage.

> R-04 Reviewer note: The 5xx check is scoped to the happy-path step in both cicd-pipeline.md and monitoring-design.md; the failure-path 503 is expected.

> R-05 Reviewer note: The Jaeger lookup is polled every 2 s for at most 30 s. The start timings (180 s and 5 minutes) are measured with images pre-pulled, and the end-to-end check is a merge gate.

> R-06 Reviewer note: The "Enforcement" paragraph names the mechanism per hop (route response timeout plus 1 s connect, overall request timeouts, abort signal). The Collector exports over OTLP to Jaeger.

> R-07 Reviewer note: Third-party images are scanned weekly by `image-scan.yml`, non-blocking, with the reason given. The frontend has no affirmed coverage floor, so its report is informative and SonarCloud tracks it.

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| sensor-traceability (infrastructure-design) | PASS: no gaps, orphans or invalid entries | Traceability is complete. |

### Summary

All seven prior findings are resolved in the revised artifacts. Only a Minor documentation gap remains, so the design is READY.
