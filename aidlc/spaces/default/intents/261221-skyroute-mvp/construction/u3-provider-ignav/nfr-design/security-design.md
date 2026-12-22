# Security Design - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-requirements/security-requirements.md` and `tech-stack-decisions.md`, `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF1 to WF4) and `rules.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-design-questions.md`.

## Trust boundaries

```mermaid
flowchart LR
  B[Browser] -->|untrusted| G[api-gateway]
  G --> S[search-service]
  S -->|reservation first| A[provider-ignav]
  A -->|key, HTTPS| I[Ignav]
  A -->|no key| W[Stand-in]
  I -->|untrusted| A
  S --> R[(Redis)]
```

Text fallback: the browser reaches only the gateway. `search-service` calls the adapter only with a reservation. The adapter talks either to the real Ignav, with the key, or to the stand-in, without it, never to both. Answers from Ignav are untrusted.

## One switch for real calls

At start, one domain rule turns the settings into one of two modes. Everything else receives the mode and never reads the settings.

```text
CallMode = StandIn(address) | Real(apiKey)
resolve(switch, standInAddress, apiKey, profile):
  switch is exactly "true":
    refuse if the profile is test or the key is missing or malformed
    Real(apiKey)
  otherwise:
    refuse if the address is missing, or its host is ignav.com or ends with .ignav.com
    StandIn(address)          # the key is dropped here
```

- The switch is read as text and compared exactly. Spring's own conversion would also accept `yes`, `on`, `1` and `TRUE`.
- The host is compared in lower case, without a trailing dot and without its port.
- `StandIn` has no field for a key, so it cannot send one. `Real` has no field for an address: the address is a constant.
- The mode gives the client one object with the address, the optional key and the `realCall` value of every answer. In the main code only the mode creates it (ArchUnit). Tests create it directly with the address of a stub and an invented key.

| ID | Design |
| --- | --- |
| NFR17.1 | The rule above. Compose passes `${IGNAV_REAL_API:-false}`. The stack check reads the mode from the settings and `real` from the label of the adapter's metric, so it needs no direct call to the adapter |
| NFR17.2 | The refusals above, raised before any client is built |
| NFR17.3 | Address, three paths and header name are constants. `IGNAV_SEARCH_PATH` and `IGNAV_API_KEY_HEADER` are removed from the settings, code and README. The HTTP client never follows redirects, and any `3xx` is an error answer |
| NFR17.4 | `search-service` has one class that calls the adapter. Both its operations need a call place and a `CallAuthorization`, which only a reservation gives for a provider with a quota. ArchUnit: no other class uses the adapter's address |
| NFR17.5 | Links use the reserve and settle scripts of U2 on the same `quota:IGNAV` hash |
| NFR17.6 | The claim script (below) |
| NFR17.7 | `410`, `400`, `502` without `realCall` and timeouts settle as failed. A `410` also removes the stored search, in the same script that ends the claim |
| NFR17.8 | The adapter marks a call as charged when a success status arrives. Any later problem, also the time limit, gives a `502` with `realCall: true` in real mode. `search-service` reads at most 16 KB of a `502` body, and `realCall: true` settles as uncertain, which keeps the reservation |
| NFR17.9 | No retry anywhere, including the JDK client: its own retry of a failed `POST` stays off, which is its default, and a test closes the connection and counts one request. No start-up, timer or health code has access to the client |
| NFR17.10 | The `test` profile refuses real mode |
| NFR17.11 | See "Check scripts" |

## Settling a link lookup

| What came back from the adapter | Reservation |
| --- | --- |
| `200`, `realCall: true`, with or without a link | Kept |
| `200` without a readable `realCall`, or not readable at all, also when it breaks off or does not end in time | Kept |
| `502` that breaks off or does not end in time | Kept, because nobody can read whether the call was real |
| `502` with `realCall: true` | Kept |
| `200`, `realCall: false` | Given back |
| Connection to the adapter refused | Given back |
| `200` whose link fails our check | As its `realCall` says |
| `400`, `410`, any other `502` or status, no answer in time, connection lost before an answer | Given back, one failed call |

Since the review of the code, a search is settled in the same way: a `200` that breaks off, is too slow or is too large stays counted. In U2 it was given back. These are the results U2 already has; the code must choose one, so a new kind of answer cannot be left out.

## Claim scripts

Both run in Redis as one step. Keys: the stored search, the stored link, the claim.

```text
take(storingId, holder):
  if the link exists and belongs to storingId: return it
  if the claim exists: return the claim
  set the claim to RUNNING by holder, for 6 s by default
  return "taken"

finish(storingId, holder, state, link, expiresAt):
  same = the stored search still begins with storingId
  FOUND or NONE: if same, set the link until expiresAt; remove the claim if it is held by holder
  GONE:          if same, delete the stored search; mark the claim
  otherwise:     mark the claim
  (mark = set state for 5 s, only if held by holder)
```

A stored search starts with its `storingId`, a fixed 36 characters before the JSON, so the script compares it without reading the rest. Checking it also stops a late lookup from replacing the link of a newer search. The holder ends its claim in a `finally` step, so an unexpected error becomes `FAILED` and not a wait of 6 s. The settle script of the quota is sent at the same time and does not depend on this one.

Keys are built only from the provider name, the 64-character fingerprint of the search, the `storingId` and the SHA-256 of the provider's offer ID (NFR9.10). The offer ID itself is limited to 512 characters before it is decoded.

## The key

| ID | Design |
| --- | --- |
| NFR9.1 | Compose passes `${IGNAV_API_KEY:-}` to `provider-ignav` only |
| NFR9.2 | `StandIn` holds no key |
| NFR9.3 | The key is a type of its own whose text form is `[hidden]`, and only the code that sets the header can read it. The settings object replaces its text form with one that hides the key, with a test, and the actuator exposes only health and metrics. HTTP client logging stays off. The refusals name the variable, and the settings are bound as plain text, so a failed start cannot print the value |
| NFR9.4 | Blank is missing. Otherwise only visible ASCII, without spaces, up to 512 characters |

`docker compose config` prints the key in clear text once it is in `.env`. The scripts read only the lines they need from it and never save or print the rest, and the README warns about it.

## Input and output

| ID | Design |
| --- | --- |
| NFR9.5 | A counting stream stops at 5 MB. Each itinerary is read by itself into our own types, which check length and pattern. Unknown fields are skipped |
| NFR9.6 | See "Booking link check" |
| NFR9.7 | No code requests a link; ArchUnit keeps the link type away from the HTTP client except for reading answers |
| NFR9.8 | The C1 answer types have no field for the token. It travels only in C2 bodies |
| NFR9.9 | Both services build Problem Details in one place from constants, field names and the correlation ID |
| NFR9.10 | The link operation needs no body and ignores one. The body limit of U2 still applies before it, so over 16 KB answers `413`, which the C1 operation lists. ID limit and keys as above |
| NFR9.11 | No `ports` entry in Compose |

**Booking link check** (adapter): add `https://` when there is no scheme; parse strictly; take the host in lower case without a trailing dot; require `https`, no user information, at most 2048 characters, and a host with at least one dot whose last label starts with a letter. That refuses IPv4 and IPv6 addresses, also in decimal or hexadecimal form. `localhost`, `.localhost`, `.local` and `.internal` are refused too. `search-service` applies the `BookingLink` type of U2 again.

## Logs, traces and supply chain

| ID | Design |
| --- | --- |
| NFR15.1 | Ignav's error code is looked up in a fixed list and logged by its name in that list, or as `unknown`. The message is not read. Tokens and links are types whose text form is `[hidden]` |
| NFR15.2 | Labels come from enumerations |
| NFR15.3 | The convention of U2 for `/api/v1/offers/**` already covers the new address in both services; its tests get the new case |
| NFR10.1 | Dependabot, Trivy and CI as they are |
| NFR10.2 | Stub files are written by hand from the published specification, with invented airlines' prices, tokens and `example.com` links |

## Check scripts

`verify.sh` and `measure-search.sh` share one function that runs first. It reads the value of `IGNAV_REAL_API` in the resolved Compose settings and, when the adapter is running, in its container. Unless every value is read and is exactly `false`, the script ends with an error before it starts, stops or asks anything, and prints how to go back. After the check, both scripts fix `IGNAV_REAL_API=false` for every command they run, so a change of `.env` in the meantime has no effect. The Playwright tests of U4 must call the same function.

The text of `measure-search.sh` that says how to raise the daily cap with real calls on is removed.

The function also has a test script with invented settings (on, off, unreadable), run in CI.

## Threats and what remains

| Threat | Control | What remains |
| --- | --- | --- |
| Burning the allowance | Reservation, daily caps, one call for many presses | At most 30 successful and about 30 failed calls a day |
| Blocking Ignav for everyone by using up the daily cap | None; the stack is local | Gateway rate limiting belongs with a public deployment (phase 5) |
| The key leaves the adapter | Mode without address, no redirects, masked type | Anyone with access to the owner's machine can read `.env` |
| A harmful booking link | The check above | A public site chosen by Ignav is trusted |
| 50 waiting presses fill the gateway's 50 connections | Each ends within 4.5 s | Other requests may get `503` meanwhile; accepted locally |
