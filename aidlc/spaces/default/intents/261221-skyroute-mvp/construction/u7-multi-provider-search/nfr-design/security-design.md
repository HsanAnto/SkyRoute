# Security Design - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-requirements/security-requirements.md` and its Threats, `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF3 to WF6) and `rules.md` (BR1.5, BR4.1, BR6.1, BR7.2 to BR7.4, BR8.2, BR9.5), `inception/contract-design/contract-summary.md` (C1, C2, C8), ADR 0007, `nfr-design-questions.md` Q2.

Search and offers stay public, so there is no login to design. The design protects four things: the addresses the service calls, the internal header, the free allowance, and the owner's data while a load test runs.

## Trust boundaries

| Boundary | What crosses it | Control |
| --- | --- | --- |
| Browser to gateway | Search, offer ID, any header | Route list as today; the internal header is removed on arrival |
| Gateway to `search-service` | The same, without that header | Checks of U2 on every field |
| `search-service` to a site | Search, offer ID of SkyRoute Air, booking token | Fixed addresses; strict form of the ID |
| Site to `search-service` | Offers, links, errors | Untrusted: size, number, form of every field, `https` links |
| Load test to the stack | Simulated searches | Own stack, or the stack of a GitHub run; the real-call check first |

## Addresses (NFR9.1, NFR9.2, NFR9.3)

- The two new stand-ins publish no port.
- Each site has one client, built at start with the address from the configuration. A request only picks one of these clients by the provider in the offer ID, and only an active one.
- The ID of a SkyRoute Air offer must be 1 to 256 characters, only letters, digits, `-` and `_`. This is checked in the domain, before the client is reached:

| Where | When the ID breaks the rule |
| --- | --- |
| Offer details asked live | `404 /problems/not-found`, no call |
| An offer in a search answer of SkyRoute Air | Left out and counted with the reason `offer_id` |

- The client builds the path from a template with the ID as one encoded part. With the rule above nothing is left to encode; it is a second guard.
- No client follows redirects: an answer `3xx` is an answer that cannot be read.

## Answers of the sites (NFR9.4)

One reader for the three sites:

1. It counts the bytes while they arrive and stops at 2 MB by closing the connection. The shared HTTP client is then replaced, which closes that connection at once and lets the other calls finish.
2. It reads one offer at a time; an offer that cannot be read as an object is left out.
3. The name of the site in the answer must be the one that was asked. Otherwise the whole answer is refused.
4. Every offer passes the screening of U2: ID, currency, price, slices, segments and `https` link. The link of another site on a card is an ordinary offer's link, so it has passed the same check.
5. The 200 cheapest usable offers stay; the rest are counted.

The answers to a live check and to a link lookup keep the small limit of 16 KB and use the same field checks.

## Internal header (NFR9.5, NFR9.6)

- **Incoming**: the gateway removes `X-Search-Summary` from every request, with the same kind of filter that already removes `X-User-Id`.
- **Outgoing**: two filters with one task each. The header filter covers every route: just before the headers are sent it takes the header out and keeps its meaning with the request. It runs for every status, also when the gateway writes the error itself. The search time filter covers only searches and reads that meaning when the answer has ended (performance design).
- **Meaning**: the value is compared with the four agreed texts. Missing, repeated or anything else is unknown. The received text is never logged and never used as a label.
- `search-service` writes the header from two enumerations, on the `200` and the `503` of a valid search only.

## Errors, logs and measurements (NFR9.7, NFR15.1 to NFR15.3)

- Error answers keep the fixed texts of U2 and U3. Why a site failed is one value of an enumeration and goes to the log, not to the answer.
- Every label comes from an enumeration: site, status, reason, limit, circuit state, trip type, source, attempt.
- The live check puts the offer ID in its address, so its span shows the template of the address and not the address, and the client logs only the kind of failure, as today.
- The results of the load test hold a running number, times, statuses and correlation IDs. No address and no body is written.

## Allowance (NFR17.1 to NFR17.4)

The reliability design says when each happens; these are the guards.

| Guard | How |
| --- | --- |
| No call without permission | The client asks for a reservation, or for the proof that the site has no limit. Each call needs a new one; a used one cannot be given twice |
| Each reservation settled once | The part of a site owns its reservations and settles each when its call ends, whatever the end; a second settlement does nothing |
| Calls already used | `limit for the counter = cut-off - calls already used`, never under 0. The existing script receives this limit, so the check stays one step in Redis and nothing is written |
| Open circuit | Asked before the place and the reservation |

With 1,000 in total and 2 already used, the script receives 898: at 898 counted calls it refuses. With more calls already used than the cut-off it receives 0 and always refuses.

## Load test (NFR17.5 to NFR17.8)

The complete run, and every run outside GitHub, uses its own stack:

| Step of the script | Control |
| --- | --- |
| 1. Look for the normal stack by its label in Docker | Running: stop, say which command stops it; the script never stops it |
| 2. Export `COMPOSE_PROJECT_NAME`, `COMPOSE_ENV_FILES` and the network name, before any use of Compose | Every later call, also inside the existing check, works on the test's own stack and does not read `infra/docker-compose/.env`. The settings file is in the repository and holds no secret |
| 3. Remove the variables of the owner's shell that Compose would use, and set real calls to off | A key in the shell does not reach the test |
| 4. Run the existing check that real calls are off, on the settings | Not exactly off, or not readable: stop before anything starts |
| 5. Remove what an interrupted run left of its own project, build the images, start and wait until all are healthy | Old code is never measured |
| 6. Run the check again, now on the running adapter too, and look inside it that its key is empty, reading only yes or no | Adapter not running, not off, or a key present: stop before the first search. The value is never printed |
| 7. Read the calls used and the limits; at least 20 must be free for each limited site | Fewer: stop and name the site and the limit |
| 8. At the end, also after an error or an interruption: remove the containers, network and data of its own project | The project name is fixed in the script and never comes from outside |

- On GitHub the run uses the stack of its job, which has no `.env`. Steps 4, 6 and 7 run there too. Other checks have used that stack before, so the test has a departure airport that no other check uses.
- The existing check passes when the adapter does not run, because its callers start it afterwards. Step 6 therefore asks first that it runs.
- Today the network has a fixed name, `skyroute`, which both stacks would share. It becomes a setting with that default.
- SerpApi has no real calls until U5. U5 adds its switch to steps 4 and 6; until then the check asks that its address is the stand-in's.
- A test with a replaced `docker` covers steps 1, 2, 4, 6, 7 and 8, like the existing test of the real-call check. It also fails if any call of Compose has another project or settings file.

Automated tests get the address of each site from the test itself, and there is no default address, as in U2 (NFR17.6).

**Real calls (NFR17.7).** The README's first step switches SerpApi's and SkyRoute Air's stand-ins off, the second clears the stored results, and only then real calls are turned on. This is a documented step, not a technical lock.

## Secrets and supply chain (NFR9.8, NFR10.1, NFR10.2)

- No new secret. The settings file of the load test holds only names, numbers and `false`.
- `gitleaks`, Dependabot and Trivy run as today. The circuit breaker is another module of the Resilience4j version already in use.
- The k6 image is pinned to a version in the Compose file, which is its only place.

## Threats

| Threat | Where it is stopped |
| --- | --- |
| A visitor burns the allowance | Daily and failed-call caps in the script; one retry at most, each with its own reservation |
| A visitor makes a site pause for everybody | A `4xx` is not counted by the circuit; a pause lasts 30 s |
| Harmful or huge answers | The reader and the screening |
| Falsified measurements | Header removed on arrival |
| A changed offer ID reaches an internal address | Form of the ID, fixed addresses, encoded template |
| A load test changes the owner's data or spends real calls | Own project, own settings file, eight steps above |

Accepted as before: without a limit for each visitor, one visitor can use up the day's cap.
