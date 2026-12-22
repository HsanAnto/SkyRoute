# Logical Components - u2-search-service

Inputs: `construction/u2-search-service/nfr-requirements/` (all files), `construction/u2-search-service/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md`, and the designs in this folder.

## Inventory

| Component | Kind | Role | If it fails | Isolation |
| --- | --- | --- | --- | --- |
| api-gateway | Service, changed here | Routes the three C1 paths; 50 connections; offer IDs hidden in spans | Every page fails | 4 s limit |
| search-service | Service, built here | C1 | Searches fail; the rest of the stack runs | One container, 384 MB heap |
| Redis | Shared store, changed here | Stored results and counters | Searches and offer details `503`; airports work | 200 ms per use; internal network |
| `redis-data` volume | Storage, new | Keeps the counters | Counters restart from 0 | Restore steps in the README |
| provider-ignav | Service, unchanged until U3 | C2 | Only stored searches work | 3 s limit, 50 calls |
| Exchange-rate file | Configuration, new | C7 | The service does not start | Mounted read-only |
| Airport snapshot | Resource, new | Suggestions and validation | The service does not start | Inside the image |
| Collector, Jaeger, Prometheus | Observability, unchanged | Traces and metrics | Searches unaffected | Asynchronous |

## Inside search-service

```mermaid
flowchart TB
  subgraph in [adapters in]
    W[Web: airports, searches, offers]
    F[Filters: correlation, body size]
  end
  subgraph app [application]
    U1[SuggestAirports]
    U2[SearchFlights]
    U3[GetOffer]
    PO[Ports: ProviderSearch, StoredResults, Quota, Airports, Rates, SearchMetrics]
  end
  D[domain: request rules, pricing, ordering, status, limits, offer ID]
  subgraph out [adapters out]
    H[Provider client with time limit]
    RS[Redis: results]
    RQ[Redis: quota scripts]
    FI[Files: airports, rates]
    ME[Metrics]
  end
  F --> W --> U1 & U2 & U3
  U1 & U2 & U3 --> D
  U1 & U2 & U3 --> PO
  H & RS & RQ & FI & ME -.implement.-> PO
```

Text fallback: the web adapter calls three use cases, which use the domain and the ports. The provider client, the two Redis adapters, the file readers and the metrics implement the ports. The domain knows none of them.

## Failure domains

- **Provider**: contained by the time limit, the 50-call limit and the reservation. Reaches only searches that are not stored.
- **Redis**: contained by the 200 ms limit. Reaches searches and offer details.
- **Reference files**: checked once, at start.

## Shared resources

- Redis is used only by this service in this Unit. Keys have the prefixes `search:` and `quota:`; another service must use its own prefix and must not write entries without expiry beyond small, bounded ones.
- The rate file will also be read by booking-service in phase 3.

## Where the patterns apply

| Pattern | Component |
| --- | --- |
| Cache aside with expiry | SearchFlights, Redis: results |
| Atomic reserve and settle | Redis: quota scripts |
| Time limit and bulkhead | Provider client |
| Fail fast while disconnected | Redis client |
| Context propagation | Provider client, filters |
| Fail at start | Files, settings |
