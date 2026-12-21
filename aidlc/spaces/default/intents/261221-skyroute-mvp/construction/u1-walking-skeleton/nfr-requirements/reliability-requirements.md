# Reliability Requirements - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/functional-design/functional-spec.md` (WF1, WF3) and `rules.md` (BR1.1, BR1.6, BR2.6, BR3.4), `inception/requirements-analysis/requirements.md` (NFR13), `inception/contract-design/contract-summary.md` (C1, C2).

There is no availability target: the stack runs on demand on a laptop. Reliability here means each failure is visible, bounded and does not blank the page.

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR13.3 | Every service and infrastructure container has a health check; Compose starts a service only after the containers it needs are healthy | Stack start test |
| NFR13.4 | A container that is not healthy in time is named in the start output; the others keep running | Stack start test with one container broken |
| NFR13.5 | Adapter down, erroring or slower than 3 s gives `503 /problems/no-provider-available` with the correlation ID; the page shows the error text and stays usable | Integration and end-to-end tests (AC1.3.4, BR3.4) |
| NFR13.6 | Search stub unreachable from the gateway gives a Problem answer with the correlation ID (`503`), never an empty body; the gateway waits at most 4 s for it | Gateway test with the search stub stopped |
| NFR13.7 | The browser gives up on a search after 10 s and shows the same error text, so S0 never stays in Searching | Frontend test with a never-answering stub |
| NFR13.8 | Missing or invalid configuration stops a service at start with a message naming the key | Service start test |
| NFR11.3 | Loss of the Collector or Jaeger never fails a request or the page; spans are dropped, export retries are bounded to one per batch | Test with the observability profile off (BR2.6) |

## Quality gates that keep changes reliable

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR12.1 | Each backend service has at least 80% line coverage of its domain layer and 70% overall; a stub service with an empty domain layer is judged on the overall floor only, and the domain floor applies from the first domain class | Coverage check in CI (BR4.3) |
| NFR12.2 | No blocking static-analysis issue; until the SonarCloud project exists, the pull request says the analysis was not run | CI (BR4.4), external dependency map |
| NFR14.1 | S0 works with the keyboard alone (skip link, button, focus order), meets WCAG 2.1 AA contrast in light and dark themes, and never shows status by color alone | axe in the frontend workflow with no serious or critical violation; component tests |

## Recovery

- Restarting a container restores it; there is no state to recover in the skeleton.
- Rollback of a change is reverting its squash commit and restarting the stack (team Deployment practices).
