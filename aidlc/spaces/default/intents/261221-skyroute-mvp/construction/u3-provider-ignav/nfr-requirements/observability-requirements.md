# Observability Requirements - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF3) and `rules.md` (BR3.3, BR3.6, BR3.8, BR5.9), `inception/requirements-analysis/requirements.md` (NFR11, FR16.1 to FR16.3), `inception/contract-design/contract-summary.md` (C8), `nfr-requirements-questions.md`.

The tracing, logging, health and metrics base stays as it is. This Unit adds what Ignav and the booking links need.

## Tracing

| ID | Requirement |
| --- | --- |
| NFR11.1 | One trace covers the gateway, `search-service`, its uses of Redis, the adapter and the call to Ignav, for a search and for a link; every span of our services carries `correlation.id` |
| NFR11.2 | `X-Correlation-Id` reaches the adapter on both operations. It is not sent to Ignav, and neither are our trace headers |
| NFR11.3 | The span of the call to Ignav says whether it was real and how it ended; a failure marks it as failed |
| NFR11.4 | A press that waited for another says so in its span |

## Logging

| ID | Requirement |
| --- | --- |
| NFR11.5 | At start the adapter logs once, at `INFO`, whether real calls are on, and at `WARN` when they are |
| NFR11.6 | One line per call to Ignav: operation, real or not, result, latency, offers returned, left out by reason and left out by the limit of 200. `INFO` when it worked, `WARN` when it failed |
| NFR11.7 | A refused key, a billing stop, an unverified account or a spending limit is logged at `ERROR` as needing the owner, with Ignav's known error code |
| NFR11.8 | One line per press in `search-service`: provider, result and latency |

A start with real calls on logs only the `WARN` line. The limits on log content are NFR15.1 to NFR15.3 in `security-requirements.md`.

## Metrics

| ID | Metric | Service | Labels |
| --- | --- | --- | --- |
| NFR11.9 | Ignav call duration, as a histogram | Adapter | operation: search or link; real: true or false; result |
| NFR11.10 | Itineraries left out, count | Adapter | reason, including the limit of 200 |
| NFR11.11 | Link presses, count | `search-service` | provider; result: stored, found, none, paused, gone, failed, not started. A press that waited counts with the result it gave |
| NFR11.12 | Link press duration, as a histogram | `search-service` | provider |

Calls used and their limits are already measured and now include links. Redis failures are already counted and gain the new operations.

## Indicators

| Indicator | Definition | Objective in phase 1 |
| --- | --- | --- |
| Ignav success | Share of calls to Ignav that did not fail | 100% on the stand-in; with the real Ignav it is only observed |
| Link found | Share of lookups that gave a link | Observed in the real-key demo |
| Known link latency | Share of stored links answered under 200 ms | 95% on the local script (NFR2.1) |
| Allowance used | Used calls divided by the limit | Never over 100% |

## Dashboards and alerts

- No new dashboard: U7 adds the provider dashboard in phase 2. Until then the metrics are read in Prometheus.
- No alerts in this intent: the stack runs on demand on a laptop.
