# Monitoring Design - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-design/observability-design.md`, `reliability-design.md`, `scalability-design.md`, `logical-components.md`, `infrastructure-specification.md`.

Prometheus already reads both services every 15 s, so the new measurements need no new configuration.

## Metrics & KPIs

| Metric | Source | Threshold | Why it matters |
| --- | --- | --- | --- |
| `skyroute_ignav_calls_seconds` by operation, real and result | Adapter | Search under 3.7 s, link under 3.2 s | How fast and how reliable Ignav is (NFR11.9) |
| The same with `real="true"` | Adapter | 0 unless the owner turned real calls on | Shows any real call, whoever caused it |
| `skyroute_ignav_left_out_total` by reason | Adapter | 0 for the normal stand-in answers | Ignav changing its format, or the limit of 200 (NFR11.10) |
| `skyroute_booking_link_presses_total` by result | `search-service` | Informative | What travelers get when they press (NFR11.11) |
| `skyroute_booking_link_duration_seconds` | `search-service` | Always under 4.5 s | Time of a press (NFR11.12) |
| `skyroute_quota_used`, `skyroute_quota_cutoff` | `search-service`, as in U2 | Used never above the cut-off | Now searches and links together |
| `skyroute_redis_failures_total` | `search-service`, as in U2 | 0 while Redis runs | New operations: claim, follow, finish |

## Alerts

| Alert | Condition | Severity | Routes to |
| --- | --- | --- | --- |
| None in this intent | - | - | The stack runs on demand on a laptop. A problem with the Ignav account is one `ERROR` log line for each call |

## SLIs / SLOs

| SLI | SLO target | Measurement window |
| --- | --- | --- |
| Calls to the stand-in that did not fail | 100% | One `verify.sh` run, before the adapter is stopped |
| Links already looked up, under 200 ms | 95% | 100 calls of `measure-search.sh` |
| 20 searches at once, under 4.8 s | 100% | One `measure-search.sh` run |
| Allowance used against the cut-off | At most 100% | Always |

Ignav's own speed and success have no target until the real-key demo.

## Logs & Tracing

| Topic | Configuration |
| --- | --- |
| Logs | JSON on standard output as today. One line at start with the mode, one for each call to Ignav, one for each press |
| Reading them | `docker compose logs provider-ignav`; the README shows how to filter calls and account problems |
| Traces | Same Collector and Jaeger, every request kept. New spans: `ignav.call` and `booking.link` |
| Correlation | `correlation.id` on every span of our services; nothing of ours is sent to Ignav |
| Hidden values | Key, tokens, links and offer IDs, as in the security design. The logs CI keeps for 7 days contain only stand-in data |

## Dashboard

None is added. U7 brings the provider dashboard. Until then the adapter README has four Prometheus queries: calls by result, slowest 5% of calls, calls used today (from the quota counter, because Prometheus here keeps only 2 hours) and allowance left.
