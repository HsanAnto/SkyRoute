# Scalability Design - u2-search-service

Inputs: `construction/u2-search-service/nfr-requirements/scalability-requirements.md` and `tech-stack-decisions.md`, `construction/u2-search-service/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1, C2), `nfr-design-questions.md`.

## Design per requirement

| ID | Design |
| --- | --- |
| NFR16.3 | Gateway pool of 50, virtual threads and 50 adapter calls at once leave room above the 20 of the target. The daily cap is raised with an environment variable for the check |
| NFR16.4 | No sessions, no local cache of results or counters. Airports and rates are read-only. The reserve script runs inside Redis, so the limits also hold with several instances |
| NFR16.5 | The size of the JSON is checked before storing; over 1 MB it is skipped and counted as a failed store |
| NFR16.6 | `maxmemory 80mb` and `maxmemory-policy volatile-ttl`. Only stored results have an expiry, so only they can be removed. If nothing can be removed, writes fail: a store failure is harmless, and a failed reservation means no call |
| NFR17.4 | The reserve script removes ended fields. The hash holds at most 7: `lifetime`, two months, two days and two failed days |

## How load moves through the service

```mermaid
flowchart LR
  G[Gateway: 50 connections] --> V[Virtual threads]
  V --> C{Stored?}
  C -->|yes| P[Price and order]
  C -->|no| L[50 calls at once] --> Q[Reserve in Redis] --> A[Adapter]
  A --> P
```

Text fallback: the gateway holds up to 50 connections; each request runs on a virtual thread. A stored search goes straight to pricing. Any other search takes one of 50 places, reserves a call in Redis, calls the adapter, then prices.

## Capacity thresholds

| Resource | Expected | Limit |
| --- | --- | --- |
| Stored result | About 50 KB | 1 MB |
| Stored results at once | Tens | About 1,000 (50 MB) |
| Counters | 1 hash per provider | 7 fields |
| Real calls | At most 30 a day | Daily cap |

## Not designed here

Automatic scaling, load balancing between instances and Redis partitioning have no use on one laptop. ECS and ElastiCache sizing is phase 5 work. Two equal searches at the same moment both call the provider; joining them is not worth its complexity while the daily cap bounds the cost.
