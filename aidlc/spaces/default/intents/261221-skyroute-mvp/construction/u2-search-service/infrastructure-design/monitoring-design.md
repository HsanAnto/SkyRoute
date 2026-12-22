# Monitoring Design - u2-search-service

Inputs: `construction/u2-search-service/nfr-design/observability-design.md`, `reliability-design.md`, `scalability-design.md`, `logical-components.md`, `infrastructure-specification.md`.

Prometheus already scrapes the service every 15 s, so the new measurements need no new configuration.

## Metrics & KPIs

| Metric | Source | Threshold | Why it matters |
| --- | --- | --- | --- |
| `skyroute_provider_search_seconds` | Provider client | Under 3 s always | How slow the provider is (NFR11.7) |
| `skyroute_provider_outcomes_total` by status | Search | Informative | Failures and skips (NFR11.8) |
| `skyroute_cache_reads_total` by result | Redis results adapter | Informative | Share of searches that cost nothing (NFR11.9) |
| `skyroute_offers_left_out_total` by reason | Search | 0 expected with the stub | A provider sending bad offers (NFR11.10) |
| `skyroute_quota_used`, `skyroute_quota_cutoff` by limit | Redis quota adapter, every 30 s | Used never above the cut-off; for failed calls, only by the calls already running | The free allowance (NFR11.11) |
| `skyroute_redis_failures_total` by operation | Redis adapters | 0 while Redis runs | Redis trouble that health does not show (NFR11.12, NFR13.3) |
| `http_server_requests_seconds` by route | Phase 0 base | p95 under 300 ms cached | Speed seen by the gateway |

## Alerts

| Alert | Condition | Severity | Routes to |
| --- | --- | --- | --- |
| None in this intent | - | - | The stack runs on demand on a laptop; problems show in `verify.sh`, CI and the logs |

## SLIs / SLOs

| SLI | SLO target | Measurement window |
| --- | --- | --- |
| Valid searches answered `200` with the provider and Redis up | 100% | One `verify.sh` run |
| Cached searches under 300 ms | 95% | 100 calls of `measure-search.sh` |
| Airport suggestions and offer details under 200 ms | 95% | 100 calls each of `measure-search.sh` |
| Allowance used against the cut-off | At most 100% | Always |

## Logs & Tracing

| Topic | Configuration |
| --- | --- |
| Logs | ECS JSON on standard output as today, read with `docker compose logs search-service`; one line per provider outcome |
| Traces | Same Collector and Jaeger, 100% sampling. New spans: Redis commands and `provider.search` |
| Correlation | `correlation.id` on every span, the Redis ones included |
| Hidden values | The offer ID never appears in an address in the spans of the gateway or this service |

## Dashboard

None is added. The phase 0 dashboard already shows requests, errors and p95 for this service. Useful Prometheus queries, such as the share of cache hits and the allowance left, go in the service README until U7 adds the provider dashboard.
