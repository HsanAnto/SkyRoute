# Observability Requirements - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF5) and `rules.md` (BR7.1 to BR7.4), `inception/requirements-analysis/requirements.md` (NFR11, FR16.3), `inception/contract-design/contract-summary.md` (C8), `nfr-requirements-questions.md`.

The traces, logs and metrics of U2 and U3 stay. The existing metrics already carry the provider, so they cover the new sites with no change of name.

## Tracing

| ID | Requirement |
| --- | --- |
| NFR11.1 | One trace shows the gateway, the service and the three calls side by side; a retry is a span of its own with its attempt number |
| NFR11.2 | `X-Correlation-Id` is sent on every call to a site, the retry and the live offer check included, and every span carries it, although the calls run on other threads |

## Logging

| ID | Requirement |
| --- | --- |
| NFR11.3 | One line for each site and search, as in U2, now also with the number of attempts. `CIRCUIT_OPEN` is `INFO`, because the opening was already reported |
| NFR11.4 | Each change of a circuit is one line: opening at `WARN` with the site and the number of failures, closing at `INFO`. Not one line for each search it stops |

## Metrics

| ID | Metric | Labels |
| --- | --- | --- |
| NFR11.5 | Retries, count; circuit state, current value; offers not grouped or left out, count | site; site and state; site and reason |
| NFR11.6 | Whole search time at the gateway, as a histogram with limits at 0.3, 5 and 10 s, so that the share inside each target can be read exactly | trip type, source, answered |
| NFR11.7 | Calls used now include the calls already used; the cut-off stays as it is | site, limit |

## Dashboard

| ID | Requirement |
| --- | --- |
| NFR11.8 | One new Grafana dashboard, "Search across providers", loaded with the stack: for each site p50 and p95 time, share of each status, stored answers, retries, circuit state, and calls used against the cut-off |
| NFR11.9 | The same dashboard shows the whole search time at the gateway: one way and round trip apart, new and stored apart, with the targets as lines, Ignav's own time beside it, and the number of unknown and unanswered searches |
| NFR11.10 | A panel without data says "No data" and never 0. The dashboard is checked by a test that asks Prometheus for each of its queries after a few searches |

## Indicators

| Indicator | Definition | Objective in phase 2 |
| --- | --- | --- |
| New search, one way | Share of answered new searches under 5 s | 95% in the complete load test |
| New search, round trip | Share under 10 s | 95% in the complete load test |
| Stored search | Share under 300 ms | 95% in the complete load test |
| Search answered with one site failing | Share of valid searches answered `200` | 100% in the complete load test |
| Allowance used | Calls used, the ones already used included, divided by the cut-off | No new call once it has reached 100%. It can start over 100% when the calls already used are over the cut-off (BR6.2) |

For real searches the same indicators are read on the dashboard over all the data Prometheus keeps. With at most 30 real calls a day they are information, not a target to pass.

There are no alerts in this intent: the stack runs on demand on a laptop.
