# Logical Components - u4-search-ui

Inputs: `construction/u4-search-ui/nfr-requirements/` (all files), `construction/u4-search-ui/functional-design/functional-spec.md` and `frontend-components.md`, `inception/contract-design/contract-summary.md`, and the designs in this folder.

No new container, database, cache or queue. The change adds pages to the frontend, rules to its web server, and one rule to the gateway's traces.

## Inventory

| Component | Kind | Role | If it fails | Isolation |
| --- | --- | --- | --- | --- |
| Search page | Page part | Form, airports, address to form | No new search from the form; shared addresses still work | Loaded on its own |
| Results page | Page part | Search, cards | M11 with "Try again"; the search page still works | Loaded on its own; owns its search |
| Fallback page | Part of the start files | M11 when a page part does not load; "Try again" opens the same address anew | An empty main area, with header and footer | Needs nothing that is loaded later |
| Search rules, address, formats | Plain functions | Checks and texts for both pages | A wrong search could be sent; the API checks again | No page code, 80% coverage |
| ApiClient | Shared service | Every call: correlation ID, 10 s limit, errors | No call works; pages show their messages | The only way to the API |
| Airports, Search and Booking link services | Page services | Answers to outcomes | Only their own feature | One each; no shared state |
| Waiting tab | Browser tab | M35, then the provider's site | The link is offered on the card (M39) | Cut from SkyRoute when it opens |
| Trace service | Shared service | Spans of the calls, without offer IDs or typed text | No traces; the pages work | Never throws |
| nginx | Web server | Files, compression, headers, content policy | Nothing opens; the API is not affected | 64 MB, no rights, port 8080 |
| Start script | Container start | `config.json` and the headers, from two checked addresses | The container stops with a message | Runs before nginx |
| Gateway trace rule | Part of `api-gateway` | Cuts the airport query from spans | The typed text is back in traces; requests are not affected | Touches spans only |
| Playwright tests | Test | Search flow in two browsers, axe, size, times | The pull request is blocked | Outside addresses blocked |

## Failure domains

- **Browser**: one page part or one lookup can fail alone. State is not shared between pages, except what the address holds.
- **Web server**: when it is down, nothing opens. An open page keeps working, except for parts not loaded yet.
- **API**: gateway, `search-service`, Redis and the adapter, as in U2 and U3. The pages see one of the outcomes of `performance-design.md`.
- **Provider's site**: outside SkyRoute. It has its own tab and cannot reach ours.
- **Observability**: never affects a page.

## Shared resources

| Resource | Shared with | Rule |
| --- | --- | --- |
| `contracts/openapi/public-search.yaml` | `api-gateway`, `search-service` | Read only in this Unit; test data is checked against it |
| `infra/docker-compose/wiremock/ignav/` | U3 | Used as it is. BOG to GRU gives 200 offers, BOG to EZE none; the second offer has no link |
| `scripts/require-stand-in.sh`, `scripts/verify.sh` | U1 to U3 | The first is used unchanged; the second gets the marker check |
| The stack of `e2e.yml` | `verify.sh` | Playwright runs after it, when the adapter is back up. Each run uses its own dates, so it does not depend on stored results |
| Ignav allowance and daily limit of 30 | Every search and link | Tests use none (NFR17.2). The limit does not fill up either: a call to the stand-in is reserved and then given back (U2 BR5.4). After a day of runs on the local stack the day counter was 0. Only calls running at the same moment count, and two browsers run few. The tests cause no failed call, which would count towards the 30 failed calls of the day |

## Where the patterns apply

| Pattern | Components |
| --- | --- |
| Fixed set of outcomes | The three page services |
| Latest answer only | Airports, Search |
| Lookup that outlives its card | Booking link service with the waiting tab |
| Time limit of 10 s | ApiClient |
| Check at the border | Address, link and offer ID functions; the start script |
| Defense in two layers | Plain text output and the content policy |
| Load when needed | Search and results pages |
