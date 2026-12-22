# Observability Design - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-requirements/observability-requirements.md` and `security-requirements.md` (NFR15.1 to NFR15.3), `construction/u3-provider-ignav/functional-design/functional-spec.md` and `rules.md` (BR5.9), `inception/contract-design/contract-summary.md` (C8), `nfr-design-questions.md`.

## Tracing

```mermaid
sequenceDiagram
  participant G as Gateway
  participant S as search-service
  participant R as Redis
  participant A as provider-ignav
  participant I as Ignav or stand-in
  G->>S: POST booking-link
  S->>R: read search and link
  S->>R: take claim
  S->>R: reserve
  S->>A: POST /internal/v1/offers/booking-link
  A->>I: one call
  I-->>A: links
  A-->>S: link
  par
    S->>R: settle
  and
    S->>R: finish claim
  end
  S-->>G: 200
```

Text fallback: within one trace, the gateway calls `search-service`, which reads the search and the link, takes the claim, reserves, and calls the adapter. The adapter makes one call to Ignav. Then `search-service` settles and finishes the claim at the same time, and answers.

| ID | Design |
| --- | --- |
| NFR11.1 | The adapter gets its own copy of the context-propagating executor of `search-service`, so the correlation ID and the span reach the virtual thread of the call. Services share no code |
| NFR11.2 | `search-service` sends the header on both operations with its existing interceptor. The client for Ignav is built without Spring's observation support, which is what adds trace headers, and without the correlation interceptor |
| NFR11.3 | Because of that, the adapter makes the span itself: an `ignav.call` observation around the whole call, with `operation`, `real` and `result`. All results except `SUCCESS`, `EMPTY` and `GONE` mark it as failed. It carries no address |
| NFR11.4 | A `booking.link` observation around each press in `search-service`, with `provider`, `result` and `waited` |

A test checks that the stand-in receives neither `X-Correlation-Id` nor `traceparent`.

## Logging

| ID | Design |
| --- | --- |
| NFR11.5 | One line when the mode is known: "Ignav calls go to the stand-in" (`INFO`) or "Real Ignav calls are ON and use the allowance" (`WARN`) |
| NFR11.6 | One structured line for each call: `operation`, `real`, `result`, `latencyMs`, `offers`, `leftOut` by reason, `overLimit` and, for errors, `status` and `ignavCode` from the fixed list |
| NFR11.7 | The same line at `ERROR` for `OWNER_NEEDED`, with a text that says to check the Ignav account |
| NFR11.8 | One structured line for each press: `provider`, `result`, `waited`, `latencyMs` |

Levels of the line of NFR11.6: `INFO` for `SUCCESS`, `EMPTY` and `GONE`, `ERROR` for `OWNER_NEEDED`, `WARN` for the rest.

## Metrics

| ID | Name | Type | Labels |
| --- | --- | --- | --- |
| NFR11.9 | `skyroute.ignav.calls` | Timer with histogram | `operation`, `real`, `result` |
| NFR11.10 | `skyroute.ignav.left.out` | Counter | `reason`, which includes `over_limit` |
| NFR11.11 | `skyroute.booking.link.presses` | Counter | `provider`, `result` |
| NFR11.12 | `skyroute.booking.link.duration` | Timer with histogram | `provider` |

- A press that waited counts with the result it gave, so results add up to the number of presses. The number of calls is in `skyroute.ignav.calls`.
- `skyroute.redis.failures` gains the operations `claim`, `follow` and `finish`.
- `skyroute.quota.used` includes links with no change, because the counters are the same.
- A press that ends at the first read counts too: `410` as `gone`, an unreachable store as `not started`. A `404` is not counted, because it names no provider. An offer with neither link nor token counts as `none`.
- An unreadable `200`, or a link that fails our check, counts as `failed`.

## Service indicators

| Indicator | Source | Objective |
| --- | --- | --- |
| Ignav success | Share of `skyroute.ignav.calls` with `SUCCESS`, `EMPTY` or `GONE` | 100% on the stand-in |
| Link found | `found` divided by `found` and `none` | Observed only |
| Known link latency | The measuring script | 95% under 200 ms |
| Allowance used | `skyroute.quota.used` divided by `skyroute.quota.cutoff` | At most 100% |

## Dashboards and alerts

None in this Unit. The provider dashboard is U7 work and will use these metrics. The stack runs on demand on a laptop, so there are no alerts and no escalation.
