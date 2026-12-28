# Security Requirements - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF3, WF5, WF6) and `rules.md` (BR1.7, BR4.3, BR7.2 to BR7.4, BR8.2, BR9.5), `inception/requirements-analysis/requirements.md` (NFR9, NFR10, NFR15, NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C8), project Forbidden and Mandated rules, `nfr-requirements-questions.md`.

## Scope

Search and offer details stay public: no login, no personal data, no payments. The requirements of U2 and U3 on input limits, booking links, logs and Redis stay in force and now hold for every site. New here: two more sources of untrusted answers, an internal header, and a load test that must never reach a real provider.

## Access

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.1 | The stand-ins for SerpApi and SkyRoute Air are reachable only inside the Compose network | Review of the Compose file |
| NFR9.2 | The address of each site comes only from configuration, never from a request, an offer ID or a provider answer. An offer ID can only choose between the active sites | Unit test; review |
| NFR9.3 | The ID of a SkyRoute Air offer becomes part of an address when its details are asked live, so only letters, digits, `-` and `_` are accepted in it. Any other ID answers `404 /problems/not-found` with no call, and a searched offer with such an ID is left out and counted | Test with `.`, `..`, `/`, `\`, `?`, `#`, `%`, `%2e%2e` and `;` in the ID: `404`, and the stand-in receives no request. With a good ID the stand-in receives exactly the expected path |

## Input and output

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.4 | Answers of all three sites are untrusted: the size limit, the checks of every field and the rule for `https` links apply to each, also to the link of another site on a card | Unit and integration tests for each site |
| NFR9.5 | `X-Search-Summary` never reaches the browser, on any status or route. A header with that name sent by the browser is removed before the request is passed on and is never used to measure | Gateway tests for `200`, `400`, `503` and `504`, and with the header in the request |
| NFR9.6 | A header value that is not one of the four agreed is counted as unknown and never becomes a label or a log text | Gateway test |
| NFR9.7 | Error answers still carry only the problem type, a fixed text and the correlation ID; which site failed is shown only through the provider status of C1 | API tests on every error path |

## Secrets and supply chain

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.8 | This Unit needs no secret. The load test and the stand-ins hold no key, and no test or script reads `infra/docker-compose/.env` | `gitleaks`; review |
| NFR10.1 | No critical finding in the dependencies and images of the two services | Dependabot and Trivy in CI |
| NFR10.2 | The k6 image is pinned to a version, like every other image | Review of the Compose file and the workflow |

## Logs, metrics and traces

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR15.1 | Labels of the new metrics use only fixed values (site, status, trip type, source, circuit state, limit, reason); never an airport, a date, an offer or a correlation ID | Metrics tests in both services |
| NFR15.2 | Offer IDs, booking links and provider error texts never appear in logs or traces, for the three sites | Inspection of logs and exported spans in the integration tests |
| NFR15.3 | The results of the load test that are kept with a run hold times, the time and status of each site, and correlation IDs only | Review |

## Protecting the free allowance

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR17.5 | The load test stops before its first search when real calls are on for any site, or when it cannot tell | Script test with invented settings, as for the existing check of Ignav |
| NFR17.8 | The complete load test uses a stack of its own with empty data and does not take settings from `infra/docker-compose/.env`. It does not start while the normal stack is running, and removes only its own stack and data | Script test with a replaced `docker`; the counters of the normal stack are the same before and after a run |
| NFR17.6 | Automated tests use stand-ins only | Review; no address outside the test network |
| NFR17.7 | The steps to turn real Ignav calls on first switch off the stand-ins of the other sites, so that no invented price is shown beside a real one | README review |

## Threats considered

| Threat | Control |
| --- | --- |
| Someone runs many searches to burn the allowance | The daily cap, the failed-call cap and the 30-minute store of U2. A retry can use two calls for one search, but never passes a cap (NFR17.1) |
| Someone makes one site fail to pause it for everybody | A search that the site refuses (`4xx`) does not count for the circuit (BR2.4), and a pause lasts 30 s |
| One site sends harmful or huge answers | NFR9.4, NFR16.2 |
| The browser sends the internal header to falsify the measurements | NFR9.5 |
| Changed offer IDs used to reach internal addresses | NFR9.2, NFR9.3 |

Accepted: without a limit for each visitor at the gateway, one visitor can use up the day's cap. This was already accepted in U2 and does not change here.

There are no compliance obligations: no personal or payment data is handled.
