# Observability Design - u2-search-service

Inputs: `construction/u2-search-service/nfr-requirements/observability-requirements.md` and `security-requirements.md` (NFR15.1, NFR15.2), `construction/u2-search-service/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C8), `nfr-design-questions.md`.

## Tracing

```mermaid
sequenceDiagram
  participant G as Gateway
  participant S as search-service
  participant R as Redis
  participant A as provider-ignav
  G->>S: POST /api/v1/searches
  S->>R: read stored result
  S->>R: reserve
  S->>A: POST /internal/v1/offers/search
  A-->>S: offers
  par
    S->>R: settle
  and
    S->>R: store
  end
  S-->>G: 200
```

Text fallback: within one trace, the service reads from Redis, reserves a call, calls the adapter, then settles and stores at the same time, and answers the gateway.

| ID | Design |
| --- | --- |
| NFR11.1 | Lettuce reports its commands through Micrometer observations. The existing filter adds `correlation.id` when a span stops, but Redis spans stop on the Redis client's own thread, where the ID is not known. So the ID is read when an observation starts, on the calling thread, and kept with it; a test checks the attribute on the Redis and adapter spans. Redis spans carry the command name, not the key or the value |
| NFR11.2 | One `provider.search` observation around the adapter call with `provider`, `status` and `from_cache`; `TIMEOUT` and `ERROR` mark it as failed. A stored answer creates it too, with `from_cache` true and no HTTP span below it |
| NFR11.3 | The correlation ID gets a thread-local accessor like the gateway's, and the call runs through Micrometer's context-propagating executor, so the log context and the trace reach the virtual thread |

## Logging

| ID | Design |
| --- | --- |
| NFR11.4 | One structured line when a provider outcome is known, with `provider`, `status`, `latencyMs`, `offers`, `leftOut`, `fromCache` and, for failures, `reason` from a fixed list |
| NFR11.5 | `ERROR` line "reservation not settled" with `provider`, `month` and `day` |
| NFR11.6 | A small state holder turns the first Redis failure into one `WARN` and the next success into one `INFO`; the failures between them are only counted |

## Metrics

| ID | Name | Type | Labels |
| --- | --- | --- | --- |
| NFR11.7 | `skyroute.provider.search` | Timer with histogram, adapter calls only | `provider` |
| NFR11.8 | `skyroute.provider.outcomes` | Counter | `provider`, `status` |
| NFR11.9 | `skyroute.cache.reads` | Counter | `provider`, `result` |
| NFR11.10 | `skyroute.offers.left.out` | Counter | `provider`, `reason` |
| NFR11.11 | `skyroute.quota.used`, `skyroute.quota.cutoff` | Gauges | `provider`, `limit` |
| NFR11.12 | `skyroute.redis.failures` | Counter | `operation` |

The quota gauges come from a task that reads each hash every 30 s. When Redis is down the gauge reports "not a number", which Prometheus shows as a gap and not as 0.

## Service indicators

| Indicator | Source | Objective |
| --- | --- | --- |
| Search success | `http.server.requests` for `/api/v1/searches`, share of `200` | 100% in the end-to-end test |
| Cached search latency | The measuring script | 95% under 300 ms |
| Allowance used | `skyroute.quota.used` divided by `skyroute.quota.cutoff` | At most 100% |

## Dashboards and alerts

The phase 0 dashboard keeps showing requests, errors and p95 for the service. The provider dashboard is U7 work. There are no alerts and so no escalation: the stack runs on demand on a laptop.
