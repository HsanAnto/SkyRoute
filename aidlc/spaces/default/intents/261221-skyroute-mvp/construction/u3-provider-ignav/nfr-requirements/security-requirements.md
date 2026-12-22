# Security Requirements - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF3, WF4) and `rules.md` (BR1.1 to BR1.6, BR3.7, BR4.2, BR5.3 to BR5.10), `inception/requirements-analysis/requirements.md` (NFR9, NFR10, NFR15, NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C8), project Forbidden and Mandated rules, `nfr-requirements-questions.md`.

## Scope

This Unit brings the first secret of the project, the Ignav key, and the first calls that can use up a real allowance. It also sends travelers to an address chosen by a third party. These are what needs protecting. There is still no login, personal data or payment: Ignav receives route, dates, passenger counts, cabin and country, and nothing about the traveler.

## Real calls

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR17.1 | Real calls are off unless `IGNAV_REAL_API` is exactly `true`. A default Compose start, an absent `.env` and the test profile never make one | Start-up tests; stack check: the default stack reports real calls off and answers `realCall: false` |
| NFR17.2 | The adapter does not start with real calls on and no key, with real calls on in the test profile, with no stand-in address while they are off, or with a stand-in address on Ignav's domain | One start-up test for each case, also with other letter case, a subdomain, a port and a trailing dot |
| NFR17.3 | Real calls go only to `https://ignav.com`, which no setting can change. Ignav's paths and the name of the key header are fixed too: `IGNAV_SEARCH_PATH` and `IGNAV_API_KEY_HEADER` are removed, also from the README. Redirects are not followed | Unit test of the address choice; start-up test with both old settings pointing elsewhere, every request still reaches the stub; integration test with a stub that redirects |
| NFR17.4 | Every call to the adapter, search or link, holds a reservation first; with Redis down no call is made | The adapter port cannot be called without a reservation (compile time); integration test with Redis stopped, stub receives nothing |
| NFR17.5 | Searches and links together never pass a limit | Testcontainers test: one call left, 25 searches and 25 presses at once, exactly one call |
| NFR17.6 | 50 presses at once on one offer make exactly one call and all get the same link | Testcontainers test |
| NFR17.7 | Failed lookups count towards the 30 failed calls of the day, and after Ignav's first "no longer known" answer no later press on that stored search makes a call. Presses on other offers already running at that moment may each add one failed call, inside the same 30 | Integration tests for `410`, `502`, timeout, and a press after a `410` |
| NFR17.8 | A real answer that Ignav may have charged stays counted, also when it cannot be read | Adapter test: an unreadable `200` gives a `502` with `realCall: true`. `search-service` test: such a `502` keeps the reservation and counts no failed call |
| NFR17.9 | One request to the adapter makes at most one request to Ignav; nothing is called at start, on a timer or by the health check | Integration tests that count the requests received by the stub |
| NFR17.10 | Automated tests never call Ignav: no test has a key, and the real address is tested as a value only | Review: no test starts the service with real calls on |
| NFR17.11 | No check or measuring script spends real calls. `verify.sh` and `measure-search.sh` stop with an error before any search, press or restart when real calls are on, in the running adapter or in the Compose settings, or when the mode cannot be read, and say how to go back. The advice to raise the daily cap for real calls is removed from the measuring script | Run each script with the mode on, off and unreadable, with an invented key; the counters do not change |

Tests that need the behavior of real calls (NFR17.8, NFR9.3) build the adapter's client directly, marked as real, with the address of a stub and an invented key.

## The key

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.1 | The key is read from `IGNAV_API_KEY` only. Locally the owner puts it in `infra/docker-compose/.env`, which Git ignores. No file in the repository, image or Compose definition holds a value | `gitleaks` in CI; review; Compose passes the name with an empty default |
| NFR9.2 | The key is sent only to the real address, never to the stand-in | Integration test: key set, real calls off, stub receives no key header |
| NFR9.3 | The key never appears in logs, traces, metrics, error answers, start-up messages or the text form of any settings object. Only the adapter receives it | Test with a marker key that searches logs, spans, metrics and answers, also after a refused key (`401`) and a failed start |
| NFR9.4 | A blank key counts as missing. A key with a line break or a character not allowed in a header stops the start, without showing it | Start-up tests |

Changing the key: replace it in `.env` and recreate the adapter. If it leaks, revoke it on Ignav's site first. The adapter README says so.

## Input and output

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.5 | Ignav's answers are untrusted: one over 5 MB is not read further and is treated as an unreadable answer (BR3.7); unknown fields are ignored; every value kept has a type, a length or a pattern | Integration test with an oversized stub; unit tests at and past each limit |
| NFR9.6 | A booking link is given only when it is `https`, has a public host name and no user name or password, and has at most 2048 characters. A numeric address, `localhost` or a name with no dot is refused. The adapter checks it, and `search-service` checks `https` again | Unit tests with `http`, `javascript:`, `//host`, no scheme, credentials, numeric, local and over-long addresses |
| NFR9.7 | No service opens a booking link; only the traveler's browser does | Review; no code path requests it |
| NFR9.8 | The booking token never reaches the browser and is never put in an address | C1 contract test; answer test |
| NFR9.9 | Error answers carry the problem type, a fixed text, field names and the correlation ID; never Ignav's text, the key, a token or an address | API tests on every error path of both services |
| NFR9.10 | The link operation of C1 takes no body and an offer ID of at most 512 characters; Redis keys are built only from fingerprints and values this service made | API test; unit test |
| NFR9.11 | The adapter and its management port are reachable only inside the Compose network | Review of the Compose file |

## Logs and traces

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR15.1 | Logs, traces and metrics never contain a booking link, a token, Ignav's error message or a whole answer. Ignav's error code is logged only when it is on the known list, otherwise as `unknown`. For a refused link only the reason is logged | Marker test of NFR9.3 extended with a token and a link |
| NFR15.2 | Metric labels take only fixed values | Metrics test |
| NFR15.3 | The address of a link request appears in spans as its route, never with the offer ID | Span test in `search-service` and the gateway |

## Supply chain

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR10.1 | No critical finding in the dependencies and images of the changed services | Dependabot and Trivy in CI |
| NFR10.2 | Stubs are written from Ignav's published specification with invented values. If a real answer is used later to correct them, its tokens and links are replaced first | Review |

## Threats considered

| Threat | Control |
| --- | --- |
| A wrong setting makes real calls that are reported as simulated | NFR17.1 to NFR17.3: one switch decides both |
| Someone presses many links or searches to burn the allowance | NFR17.4 to NFR17.7: at most 30 successful and about 30 failed calls a day in total. Per-client rate limiting is not in this Unit |
| Another site makes a visitor's browser press a link | The browser cannot read the answer (CORS allows only our page), and the daily limits bound the calls |
| The key leaks through Git, logs or an error | NFR9.1 to NFR9.4 |
| A link that leads to a harmful or internal address | NFR9.6, NFR9.7. A public `https` site chosen by Ignav is trusted, as FR7.1 accepts |
| A redirect sends the key to another site | NFR17.3 |
| Harmful or very large content in Ignav's answers | NFR9.5, BR3.3 |
| A token of the stand-in is sent to the real Ignav | WF4 clears stored results; without that, NFR17.7 bounds the failed calls |

There are no compliance obligations: no personal or payment data. Ignav's terms, read on 2026-12-22, allow storing and showing its data without attribution.
