# Observability Design - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-requirements/observability-requirements.md` and `security-requirements.md`, `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF5) and `rules.md` (group 7), `inception/contract-design/contract-summary.md` (C8), the telemetry code of `search-service`.

## Tracing (NFR11.1, NFR11.2)

```text
gateway: POST /api/v1/searches
  search-service: POST /api/v1/searches
    provider.search  provider=IGNAV         from_cache=false
      provider.call  attempt=1
        HTTP call to the adapter
    provider.search  provider=SERPAPI       from_cache=true
    provider.search  provider=SKYROUTE_AIR  from_cache=false
      provider.call  attempt=1   (failed)
      provider.call  attempt=2
```

- `provider.search` exists today and becomes one for each site. `provider.call` is new, one for each call.
- The executor carries the span and the correlation ID to the thread of each site and of each call. The client sends `X-Correlation-Id` on every call, the retry and the live check included.
- A failed span has the status and the reason as its error, without a stack trace, as today.

## Logging (NFR11.3, NFR11.4)

| Line | Level | Fields |
| --- | --- | --- |
| `provider outcome`, one for each site and search | `INFO` for `OK` and `CIRCUIT_OPEN`, otherwise `WARN` | As today, plus `attempts` (0, 1 or 2) and `received` (offers before the screening) |
| `circuit opened` | `WARN` | Site, failed calls among the last 10, or that the trial failed |
| `circuit closed` | `INFO` | Site |
| `calls already used reach the cut-off`, at start | `WARN` | Site, calls already used, cut-off |

The start of a trial has no line of its own; the outcome of that search shows it.

## Metrics

| ID | Metric | Kind | Labels |
| --- | --- | --- | --- |
| NFR11.5 | `skyroute.provider.retries` | count | `provider` |
| NFR11.5 | `skyroute.circuit.state` | value, 1 for the present state and 0 for the others | `provider`, `state` |
| NFR11.5 | `skyroute.offers.left.out` (existing) | count | `provider`, `reason`; new reasons `over_limit` and `same_flight` |
| NFR11.5 | `skyroute.offers.not.grouped` | count | `provider` |
| NFR11.6 | `skyroute.search.time`, at the gateway | histogram | `trip_type`, `source`, `answered` |
| NFR11.7 | `skyroute.quota.used` (existing) | value | `provider`, `limit`; the lifetime value now adds the calls already used |

- `skyroute.provider.search` (existing) keeps measuring one call, so a retry is two values. The search as the site sees it is `latencyMs` in the log line.
- `skyroute.quota.cutoff` does not change: it shows the 90%, not the lower limit that the script receives.
- The histogram has fixed limits in seconds: 0.1, 0.2, **0.3**, 0.5, 1, 2, 3, 4, **5**, 6, 7, 8, 9, **10**, 11, 12 and 13.5. The three in bold are the targets, so the share inside each is exact. A p95 between two limits is an estimate, and the dashboard says so.
- A site that is switched off has no metrics.

## Dashboard (NFR11.8 to NFR11.10)

`search-across-providers.json`, loaded with the stack like the other two. The dashboard of Ignav's times stays.

| Row | Panels |
| --- | --- |
| Whole search | Share inside the target and p95, for one way and round trip, new and stored apart, with lines at 0.3, 5 and 10 s; Ignav's p95 beside it; number of searches; unknown and unanswered searches |
| Sites compared | p50 and p95 of each site; share of each status; share answered from store |
| Protection | Circuit state over time; retries; offers left out by reason |
| Allowance | Calls used against the cut-off, for each site and limit |

- Every panel shows "No data" when there is none. No query turns missing data into 0.
- The number of searches stands beside each percentage, because a p95 of 5 searches says little.
- The stack check runs a few searches, reads every query from the dashboard file and asks Prometheus for it. A query that gives an error fails the check. One that gives no data fails it too, except the queries on a short list of things that do not happen in the check, such as an open circuit.

## Indicators

| Indicator | Query in words |
| --- | --- |
| New search inside its target | Answered live searches of that trip type under 5 or 10 s, divided by all answered live ones |
| Stored search inside its target | The same with stored searches and 0.3 s |
| Search answered with one site failing | From the load test, not from the dashboard |
| Allowance used | `skyroute.quota.used` divided by `skyroute.quota.cutoff` |

The load test decides whether the targets are met. The dashboard informs about real searches, with all the data of the last 90 days or 1 GB.

There are no alerts in this intent.

## Labels and privacy

All labels come from enumerations (security design). The number of series is small: at the gateway at most 3 trip types x 3 sources x 2 answers, with 17 limits each.
