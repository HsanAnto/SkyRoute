# Observability Requirements - u2-search-service

Inputs: `construction/u2-search-service/functional-design/functional-spec.md` and `rules.md` (BR3.7, BR3.8, BR4.5, BR5.5), `inception/requirements-analysis/requirements.md` (NFR11, NFR15, FR16.1 to FR16.3), `inception/contract-design/contract-summary.md` (C8), `docs/02-architecture.md`, `nfr-requirements-questions.md`.

The tracing, logging, health and metrics base from phase 0 stays as it is. This Unit adds what the search needs.

## Tracing

| ID | Requirement |
| --- | --- |
| NFR11.1 | One trace covers the gateway, this service, each use of Redis and the adapter call; every span of this service carries `correlation.id` |
| NFR11.2 | The search span carries the provider, its status and whether the answer came from the cache; a `TIMEOUT` or `ERROR` marks the provider span as failed |
| NFR11.3 | `X-Correlation-Id` is sent on every adapter call, also when the call runs on another thread because of the time limit |

## Logging

| ID | Requirement |
| --- | --- |
| NFR11.4 | One line per provider outcome with provider, status, latency, offers returned and left out, and cache origin: `INFO` for `OK` and `SKIPPED_QUOTA`, `WARN` for `TIMEOUT` and `ERROR` with the internal reason |
| NFR11.5 | A failed return of a reservation is logged at `ERROR` with provider and periods, because the owner may want to correct the counter |
| NFR11.6 | Redis being down logs once when it starts and once when it ends, plus the search outcome lines; not one stack trace per request |

The limits on log content are NFR15.1 and NFR15.2 in `security-requirements.md`.

## Metrics

| ID | Metric | Labels |
| --- | --- | --- |
| NFR11.7 | Provider call duration, as a histogram | provider |
| NFR11.8 | Provider outcomes, count | provider, status |
| NFR11.9 | Cache reads, count | provider, result: hit, miss or error |
| NFR11.10 | Offers left out, count | provider, reason |
| NFR11.11 | Real calls used and the cut-off, current values | provider, limit: lifetime, month, day or failed calls of the day |
| NFR11.12 | Redis failures, count | operation: read, reserve, settle or store |

NFR11.11 is read from the counters at most every 30 s. When Redis is down it reports no value and never 0.

## Indicators

| Indicator | Definition | Objective in phase 1 |
| --- | --- | --- |
| Search success | Share of valid searches answered `200` while the provider and Redis run | 100% in the end-to-end test |
| Cached search latency | Share of cached searches under 300 ms | 95% on the local script (NFR2.1) |
| Allowance used | Used calls divided by the cut-off, per limit | Never over 100% |

## Dashboards and alerts

- No new dashboard in this Unit: U7 adds the provider dashboard in phase 2. Until then the metrics are read in Prometheus.
- No alerts in this intent: the stack runs on demand on a laptop.
