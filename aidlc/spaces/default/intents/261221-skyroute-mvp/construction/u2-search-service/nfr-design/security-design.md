# Security Design - u2-search-service

Inputs: `construction/u2-search-service/nfr-requirements/security-requirements.md`, `construction/u2-search-service/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-design-questions.md` Q1.

## Trust boundaries

```mermaid
flowchart LR
  B[Browser] -->|untrusted| G[api-gateway]
  G -->|untrusted content| S[search-service]
  S -->|validated values only| A[provider-ignav]
  A -->|untrusted content| S
  S --> R[(Redis)]
```

Text fallback: the browser reaches only the gateway. The service treats request content from the gateway and answers from the adapter as untrusted, and sends only validated values to the adapter and Redis.

## Design per requirement

| ID | Design |
| --- | --- |
| NFR9.1 | No security filter on the three routes. The service reads no `X-User-Id` or `Authorization` header |
| NFR9.2 | No `ports` entry for the service or Redis in the Compose file; management stays on port 9081 inside the network |
| NFR9.3 | The gateway's single `/api/v1/**` route is replaced by the three path patterns for this service. Any other path answers the gateway's plain `404`, as unknown paths do today |
| NFR9.4 | A filter before JSON parsing refuses a body over 16 KB, by its declared length and while reading when no length is given, with `413 /problems/payload-too-large`. The other limits are checked in the web adapter and again in the domain types |
| NFR9.5 | The adapter answer is read through a counting stream that stops at 5 MB; the outcome is `ERROR` and the call settles as failed (BR5.7) |
| NFR9.6 | A `BookingLink` domain type accepts only an absolute `https` address with a host and without user information; anything else becomes an absent link |
| NFR9.7 | One place builds Problem Details from constants, field names and the correlation ID. Unexpected exceptions answer `500` with a fixed text and are logged with their stack trace |
| NFR9.8 | Redis keys use the provider name from the fixed list and the 64-character fingerprint. A fingerprint read from an offer ID must match `^[0-9a-f]{64}$` before it is used |
| NFR9.9 | Redis address from the environment; no password in the `local` and `test` profiles. The `aws` profile names the variables only |
| NFR10.1 | Existing Dependabot, Trivy and CI checks cover the new libraries; the image keeps its pinned base |
| NFR10.2 | The airport snapshot sits in the service's resources with a text file giving source, download date, license and the steps to rebuild it |
| NFR15.1 | Logs name the provider, status and internal reason code. The adapter's body is never logged. A shared observation convention, one in this service and one in the gateway, writes the route template in place of the address for `/api/v1/offers/**` |
| NFR15.2 | Metric labels come from enumerations |
| NFR17.1 | Reservation by one Lua script (see below) |
| NFR17.2 | The adapter client can only be called with a reservation object, or for a provider without limits, so no code path skips the check |
| NFR17.3 | The `test` profile has no default adapter address; tests must give the stub's |
| NFR17.9 | The settle script counts failed calls (see below) |

## Protecting the allowance

Each provider has one Redis hash, `quota:{provider}`, with no expiry:

| Field | Meaning |
| --- | --- |
| `lifetime` | Successful real calls ever |
| `month:2026-12` | Successful real calls in that UTC month |
| `day:2026-12-22` | Successful real calls on that UTC day |
| `failed:2026-12-22` | Failed calls on that UTC day |

**Reserve script**: receives the names of the current month, day and failed fields, the names of the fields to keep (this month and the previous one, today and yesterday) and the cut-offs. The service works out these names in UTC, because the script has no dates of its own. The script removes every month, day or failed field that is not in the list to keep, compares every limited counter and the failed-call counter with its cut-off, and either adds 1 to `lifetime`, month and day, or changes nothing and says which limit was reached. All three counters are kept for every metered provider, even where only some have a limit, so a limit can be added later with its history.

**Settle script**: receives the fields that were increased, the name of the failed field of the day of the reservation (also when midnight has passed) and the result.

| Result | `lifetime`, month, day | `failed` |
| --- | --- | --- |
| Successful real call | Kept | - |
| Simulated call | Minus 1 | - |
| Never sent: connection refused, address not found, or connect limit reached | Minus 1 | - |
| Timeout after connecting, connection lost, error answer, or answer over 5 MB | Minus 1 | Plus 1 |
| Success answer that cannot be read, names another provider, or does not say whether it was real | Kept | - |

A field that is missing or already 0 is not reduced. Each script runs as one step in Redis, so nothing can happen between the check and the change. The service sends each script once and never repeats it, and the Redis client is set so that commands without an answer are dropped, not sent again, when the connection comes back (a test cuts the connection during a settle). A script whose answer was lost may have run, and the count then stays too high, which is the safe side.

The result comes from an enumeration with one value per row, and the adapter client must choose one, so a new kind of failure cannot be left unclassified. "Never sent" is `ConnectException`, `UnknownHostException`, `UnresolvedAddressException` or `HttpConnectTimeoutException` anywhere in the cause chain. It is checked before the general timeout, because a connect timeout is also a kind of HTTP timeout. A connection that breaks later is a failed call.

## Threats and what remains

| Threat | Control | What remains |
| --- | --- | --- |
| Burning the allowance with many searches | Daily cap 30, failed-call limit 30, stored results | About 60 calls a day at worst, plus the calls running when the failed-call limit is reached. The owner sees it in the metrics |
| Blocking the provider for everyone by using up the daily cap | None in this Unit; the stack is local | Gateway rate limiting belongs with a public deployment (phase 5) |
| Script or tracking address in a booking link | `https` only | The provider's own site is trusted once opened |
| Very large or malformed input | Limits of NFR9.4 and NFR9.5 | - |

No personal data is handled, so there are no retention or encryption controls beyond the 30-minute expiry.
