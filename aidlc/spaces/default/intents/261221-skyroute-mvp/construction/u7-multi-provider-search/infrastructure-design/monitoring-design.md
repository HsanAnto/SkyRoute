# Monitoring Design - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-design/observability-design.md`, `performance-design.md`, `reliability-design.md`, `scalability-design.md`, `logical-components.md`, `infrastructure-specification.md`.

Prometheus already reads the three services every 15 s, so the new measurements need no new configuration. The stand-ins and k6 are not read.

## Metrics & KPIs

| Metric in Prometheus | Source | Threshold | Why it matters |
| --- | --- | --- | --- |
| `skyroute_search_time_seconds` by trip type, source and answered | `api-gateway` | 95% under 5 s one way, 10 s round trip, 0.3 s stored | What a traveler waits (NFR11.6) |
| The same with trip type `unknown` | `api-gateway` | 0 in a healthy stack | Searches without an answer of the service |
| `skyroute_provider_search_seconds` by site | `search-service` | Ignav under 12.3 s, others under 4 s | Speed of each site |
| `skyroute_provider_outcomes_total` by site and status | `search-service` | Informative | Which site fails and how |
| `skyroute_provider_retries_total` by site | `search-service` | Informative | Each one can use a second call |
| `skyroute_circuit_state` by site and state | `search-service` | `closed` | A site left alone |
| `skyroute_offers_not_grouped_total`, `skyroute_offers_left_out_total` | `search-service` | 0 not grouped with the stand-ins | An adapter that writes flight numbers in another form |
| `skyroute_quota_used`, `skyroute_quota_cutoff` | `search-service` | Used under the cut-off | The free allowance, calls already used included |
| `jvm_memory_used_bytes` (heap) | Both services | Under 384 MB | NFR16.1 |

## Alerts

| Alert | Condition | Severity | Routes to |
| --- | --- | --- | --- |
| None in this intent | - | - | The stack runs on demand on a laptop. An opened circuit is one `WARN` log line |

## SLIs / SLOs

| SLI | SLO target | Measurement window |
| --- | --- | --- |
| New one-way searches under 5 s | 95% | Each new-search step of `load-test.sh`, at least 200 searches in the complete run and 100 in the short one |
| New round-trip searches under 10 s | 95% | The same |
| Stored searches under 300 ms | 95% | 500 searches in the complete run, 200 in the short one |
| Searches answered `200` with SkyRoute Air failing | 100% | The failing step |
| Rounds of 20 at once without a failure | 100% | 70 rounds in the complete run, 1 in the short one |
| Allowance used against the cut-off | No call at 100% or over | Always |

For real searches the first three are read on the dashboard over up to 90 days of data. They inform and do not decide anything.

## Logs & Tracing

| Topic | Configuration |
| --- | --- |
| Logs | JSON on standard output as today; the lines of the observability design |
| Load test | For a search that fails, the script takes the lines with its correlation ID from the three services and keeps them with the results |
| Traces | Same Collector and Jaeger, every request kept. A load test makes about 2,500 traces on its own stack; Jaeger keeps them in memory with the limit it has today |
| Correlation | k6 sends its own correlation ID with each search, in the form of C8 |
| Hidden values | Offer IDs, links and tokens, as in the security design |

## Dashboard

File `infra/docker-compose/grafana/dashboards/search-across-providers.json`, loaded like the other two.

| Row | Panel | Shows |
| --- | --- | --- |
| Whole search | Inside the target | Four numbers: one way and round trip, new and stored, with the number of searches |
| Whole search | p95 over time | The same four, lines at 0.3, 5 and 10 s, and Ignav's own p95 |
| Whole search | Unknown and unanswered | Number of searches |
| Sites compared | p50 and p95 by site | Seconds |
| Sites compared | Status by site | Share of each status |
| Sites compared | From store | Share by site |
| Protection | Circuit | State over time, one line for each site |
| Protection | Retries, offers left out and not grouped | Numbers by site and reason |
| Allowance | Used against the cut-off | One bar for each site and limit |

- The colors of the three sites are the same in every panel, and each line also has its name.
- `ignav-response-times.json` stays: it separates real calls from simulated ones, which this dashboard does not. On your stack the new dashboard therefore mixes both, and its description says so.
- `verify.sh` checks every query (observability design). The list of queries that may have no data is in the script, with the reason beside each.
