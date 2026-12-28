# Logical Components - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-requirements/` (all files), `construction/u7-multi-provider-search/functional-design/functional-spec.md` and `entities.md`, `inception/contract-design/contract-summary.md`, the code of `search-service` and `api-gateway`, and the designs in this folder.

## Inventory

| Component | Kind | Role | If it fails | Isolation |
| --- | --- | --- | --- | --- |
| api-gateway | Service, changed here | Passes searches on and measures them | Every page fails | Limit of 13.5 s, 50 connections |
| search-service | Service, changed here | Three sites, grouping, order, allowance | Searches and offers fail | One container, 384 MB heap |
| provider-ignav | Service, not changed | C2 for Ignav | The other two still answer | Its circuit, 50 places, 12.3 s |
| Stand-in for SerpApi (WireMock) | Test double, new, until U5 | C2 for SerpApi | The other two still answer | Its circuit, 50 places, 4 s |
| Stand-in for SkyRoute Air (WireMock) | Test double, new, until U6 | C2 for SkyRoute Air, with a failure switch | The other two still answer | The same |
| Stand-in for Ignav (WireMock) | Test double, new answers | Simulated Ignav behind its adapter | Ignav fails | As provider-ignav |
| Redis | Shared store, not changed | Stored results, links, counters | Only SkyRoute Air is asked | 200 ms for each use |
| Load test (k6 and its script) | Tooling, new | Proves the targets | Nothing in use | Own stack |
| Dashboard | Tooling, new | Compares the sites, shows the whole time | Nothing in use | - |

## Inside search-service

```mermaid
flowchart TB
  W[Web: search, offer details, link] --> SF[SearchFlights: one task for each site]
  W --> GO[GetOffer: stored or live]
  SF --> AS[AskSite: store, circuit, place, reservation, call, retry]
  SF --> D[domain: grouping, score, tags, status, summary]
  AS --> PC[Port: circuit]
  AS --> PP[Port: site]
  AS --> PQ[Port: allowance]
  AS --> PS[Port: stored results]
  GO --> PP
  GO --> PS
  RC[Resilience4j circuit] -.implements.-> PC
  HC[Site client: places, time, reader] -.implements.-> PP
  RQ[Redis: counters] -.implements.-> PQ
  RS[Redis: stored results] -.implements.-> PS
```

Text fallback: the web layer calls the search, the offer details and the link. The search starts one `AskSite` for each site and gives the results to the domain for grouping, scoring and tags. `AskSite` uses four ports: circuit, site, allowance and stored results. The details use the site or the stored results. Resilience4j, the HTTP client and Redis implement the ports.

| Part | Layer | Change |
| --- | --- | --- |
| Offer grouping, best score, tags, search summary | Domain | New |
| `SearchStatus`, `OfferScreening`, `Offer`, `ProviderProfile` | Domain | Several sites, at most 200 offers, other sites, calls already used |
| `AskSite` | Application | New: the part of one site, taken out of `SearchFlights` |
| `SearchFlights` | Application | Starts the parts, waits, builds the answer |
| `GetOffer` | Application | Live for a site that is never stored |
| `RequestBookingLink` | Application | Finds the site of the offer; the rest stays |
| Circuit | Application (port), adapter out | New |
| Site client | Adapter out | Replaces `IgnavProviderClient`; one object for each site |
| Stored results in Redis | Adapter out | Stops writing at 1 MB |
| Quota gauges, search telemetry | Adapter out | For each site; new metrics |
| Settings | Config | One block for each site, the circuit, the weights |

## Inside api-gateway

| Part | Layer | Role |
| --- | --- | --- |
| Header filter, every route | Adapter in | Takes the summary header out of the answer and keeps its meaning |
| Search time filter, searches only | Adapter in | Time and one record, with that meaning |
| Meaning of the summary | Domain | One of the four values, or unknown |
| Route settings | Config | Removes the header from requests |

## Failure domains

- **One site**: contained by its time limit, places and circuit. Reaches only its own offers.
- **Redis**: contained by 200 ms for each use. Reaches the sites with an allowance, stored results and links.
- **search-service**: reaches every search; the gateway answers `503` or `504` and records it as unknown.
- **The measurement**: reaches only the numbers.
- **A load test**: reaches only its own stack.

## Shared resources

- The executor of virtual threads is shared by the parts, the calls and Redis. It has no limit; the places are the limit.
- The 50 places of a site are shared by its searches, links and live checks.
- The one Redis connection is shared by all, as today.
- The heap of 384 MB is shared by the three sites; 2 MB and 200 offers for each answer protect it.

## Where the patterns apply

| Pattern | Component |
| --- | --- |
| Bulkhead, time limit, streaming read with a limit | Site client |
| Circuit breaker | Circuit adapter, decided by `AskSite` |
| Retry once with a new reservation | `AskSite` |
| Atomic reserve with a lowered limit | Redis script, not changed |
| Cache aside | `AskSite` and stored results |
| Partial answer | `SearchFlights` and the search status |
| Context propagation | Executor and site client |
| Measuring at the edge | Search time filter |

## For Infrastructure Design

- `search-service`: heap 384 MB, container 704 MB, new settings with defaults, waits for the two stand-ins.
- Two WireMock containers without published ports, in the `apps` profile, each with its own files.
- k6 as a service of the Compose file with a profile of its own, pinned, 256 MB, results in a folder that Git ignores.
- The network name as a setting; the settings file of the load test.
- `e2e.yml`: the short load test after the browser tests, and its results kept.
- `verify.sh` and `measure-search.sh`: the changes listed in the reliability design.
- Prometheus needs no change: it already reads the three services.
- The two stand-ins stay in use for the automatic tests of the stack after U5 and U6, or are removed there; those Units decide.
