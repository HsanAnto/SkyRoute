# Security Requirements - u2-search-service

Inputs: `construction/u2-search-service/functional-design/functional-spec.md` and `rules.md` (BR1.3, BR2.1 to BR2.6, BR3.2, BR3.3, BR7.3), `inception/requirements-analysis/requirements.md` (NFR9, NFR10, NFR15, NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C8), project Forbidden and Mandated rules, `nfr-requirements-questions.md`.

## Scope

Search, airports and offer details are public: no login, no personal data, no payments. The service holds no provider key; keys live in the adapters. What needs protecting is the free provider allowance, the logs and the browser that shows the results. Provider answers are treated as untrusted input.

## Access

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.1 | The three C1 operations need no token; the service trusts no identity header | Review; API test without a token |
| NFR9.2 | The service, its management port and Redis are reachable only inside the Compose network; only the gateway is published | Review of the Compose file |
| NFR9.3 | The gateway routes `/api/v1/airports`, `/api/v1/searches` and `/api/v1/offers/**` to this service and nothing under `/internal` | Gateway route test |

## Input and output

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.4 | Every input has a limit: query 60 characters, offer ID 512, request body 16 KB, passenger counts and dates as in BR2.3 to BR2.5. Over the limit answers `400`, or `404` for the offer ID, or `413 /problems/payload-too-large` for the body (added to C1), before Redis or a provider is used | API tests at and just past each limit |
| NFR9.5 | A provider answer over 5 MB is abandoned as `ERROR` and counts against the day's failed-call limit (BR5.7) | Integration test with an oversized stub |
| NFR9.6 | A booking link is returned only when it is an absolute `https` address; any other value is removed, so a provider cannot place a script address on the page | Unit tests with `http`, `javascript:`, relative and malformed values |
| NFR9.7 | Error answers carry the problem type, a fixed text, the invalid field names and the correlation ID; never a stack trace, a provider message or an internal address | API tests on every error path |
| NFR9.8 | Redis keys are built only from validated values or fixed-length fingerprints, never from raw request text | Unit test; review |

## Secrets and supply chain

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.9 | No secret is needed or stored by this service. Redis has no password locally, because it is not published to the host; the `aws` profile reads its credentials from the environment (phase 5) | Secret scan; review |
| NFR10.1 | No critical finding in the dependencies and the image of the service | Dependabot and Trivy in CI |
| NFR10.2 | The airport snapshot is committed with its source, date and license, and is never downloaded at build or start | Review |

## Logs and traces

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR15.1 | Logs, metrics and traces never contain booking links, provider error bodies, offer IDs that could not be read, or request bodies. Route, dates and currency may be logged only after validation. In the spans of this service and of the gateway, the address of an offer request shows the route `/api/v1/offers/{offerId}`, never the ID | Inspection of logs and exported spans in the integration tests of both services |
| NFR15.2 | Metric labels use only fixed values (provider, status, limit, reason), never request text | Review; metrics test |

## Protecting the free allowance

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR17.1 | Counted calls never pass a cut-off, also with searches running at once | Testcontainers test: 50 threads with 1 call left, exactly one call is made |
| NFR17.9 | Calls that fail, which the provider may still have charged, are limited to 30 per provider and UTC day (configurable), plus at most the calls already running at that moment (BR5.7) | Testcontainers test: 30 failed calls, then no call reaches the stub; the quota counters are unchanged; a refused connection, an unknown host name and a connect timeout are not counted |
| NFR17.2 | No provider with a quota is called when its counters cannot be read or changed | Integration test with Redis stopped: the provider stub receives no call |
| NFR17.3 | Automated tests use stub providers only | Review; tests run with no provider address outside the test network |

## Threats considered

| Threat | Control |
| --- | --- |
| Someone runs many searches to burn the allowance | NFR17.1, NFR17.9, the daily cap and the 30-minute cache: a day costs at most 30 successful and about 30 failed calls. Per-client rate limiting at the gateway is not in this Unit |
| Harmful content in a provider answer | NFR9.5, NFR9.6, BR3.3 |
| Text injected into logs | NFR15.1, NFR9.4 |
| Changed or guessed offer IDs | They only name public offers (BR7.3); nothing is authorized by them |
| Outdated airport or library data | NFR10.1, NFR10.2 |

There are no compliance obligations: the service handles no personal or payment data.
