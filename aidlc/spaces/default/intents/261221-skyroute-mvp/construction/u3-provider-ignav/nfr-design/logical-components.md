# Logical Components - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-requirements/` (all files), `construction/u3-provider-ignav/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md`, and the designs in this folder.

## Inventory

| Component | Kind | Role | If it fails | Isolation |
| --- | --- | --- | --- | --- |
| api-gateway | Service, one setting changed | Route limit of 5 s | Every page fails | 5 s limit |
| search-service | Service, changed here | The press, claims, links, quota | Searches and links fail | One container, 224 MB heap |
| provider-ignav | Service, rebuilt here | C2 for Ignav | Only stored searches and links work | 4 s and 3.5 s limits, 50 calls |
| Redis | Shared store, new entries | Searches, links, claims, counters | Searches and presses `503` | 200 ms per use |
| Stand-in (WireMock) | Test double, new stubs | Simulated Ignav, used by default | New searches fail in stand-in mode | Internal network |
| Ignav | External, off by default | Fares and links | As the adapter | 3.7 s and 3.2 s limits, reservation |
| Check scripts | Tooling, changed here | Stack check and measurements | - | Stop when real calls are on |

## Inside provider-ignav

```mermaid
flowchart TB
  W[Web: search, booking link] --> U[Use cases: SearchFares, FindBookingLink]
  U --> D[domain: call mode, mapping rules, offer ID, limit of 200, link choice, link check]
  U --> P[Port: Ignav]
  C[Ignav client: time limit, one call, streaming reader] -.implements.-> P
  T[Telemetry: call log, metrics, span] -.implements.-> M[Port: call metrics]
  U --> M
```

Text fallback: the web adapter calls two use cases. They use the domain rules, a port to Ignav and a port for measurements. The Ignav client and the telemetry implement the ports. The domain knows none of them.

## Inside search-service: what is added

| Part | Layer | Role |
| --- | --- | --- |
| `RequestBookingLink` | Application | The press: read, claim, wait or look up, settle, answer |
| Press outcome and its settling | Domain | One result for every end of a press |
| `BookingLinksPort` | Application | Read, take, follow and finish |
| Redis: links and claims | Adapter out | The two scripts |
| Provider client | Adapter out | Second operation and second time limit in the existing class |
| Web: booking link | Adapter in | The new C1 operation |
| `ProviderContract` | Adapter out | Reads `bookingToken`, the link answer and `realCall` of a `502` |
| `ProviderOffer`, `Offer` | Domain | Carry the token; `Offer` shows only `bookingLinkOnRequest` |
| `StoredResult` and its Redis adapter | Application, adapter out | `storingId`, `expiresAt`, format 2; reading takes the 36 characters off before the JSON |
| `GetOffer` | Application | Shows `bookingLinkOnRequest` when the offer has a token and no link; what it reads is stored by definition |

`SearchFlights` changes in what it stores and in showing `bookingLinkOnRequest`. For that, storing now reports whether it stored, because a failed or too large store means no link on request (BR5.1).

## Failure domains

- **Ignav**: contained by the time limits, the reservation and the claim. Reaches only searches and links that are not stored.
- **Redis**: contained by the 200 ms limit. Reaches searches, offer details and presses; no provider call is made without it.
- **A wrong setting**: contained by the start. Reaches only the adapter.
- **The key**: held by one container and one class.

## Shared resources

- The 50 call places and the quota counters are shared by searches and links, on purpose: Ignav charges both to one allowance. Many presses can therefore pause searches for the day.
- The stub files are shared by Compose and the adapter's tests.
- Redis prefixes stay `search:` and `quota:`, both of `search-service`.

## Where the patterns apply

| Pattern | Component |
| --- | --- |
| Safe default, fail at start | Call mode |
| Time limit | Ignav client, provider client |
| Bulkhead | Provider client |
| Atomic reserve and settle | Redis: quota scripts |
| One call for many requests | Redis: claim scripts, `RequestBookingLink` |
| Cache aside with expiry | Stored searches and links |
| Streaming read with a size limit | Ignav client |
| Context propagation | Both clients |

## For Infrastructure Design

- Compose: `IGNAV_REAL_API`, `IGNAV_API_KEY`, `IGNAV_INCLUDE_AGENCIES` and the five time limits, all with defaults.
- New stubs in `infra/docker-compose/wiremock/ignav/`.
- The adapter needs access to the internet only in real mode. The Compose network already allows it, and no port is published.
