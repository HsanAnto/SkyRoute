# Performance Design - u4-search-ui

Inputs: `construction/u4-search-ui/nfr-requirements/performance-requirements.md`, `security-requirements.md` and `tech-stack-decisions.md`, `construction/u4-search-ui/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1), `nfr-design-questions.md`. Failure behavior is here too, because a `ui` Unit has no reliability file.

## Loading the pages (NFR1.5, NFR1.6)

| Part | Holds | Loaded |
| --- | --- | --- |
| Start | Shell, router, `ApiClient`, trace service, theme | First |
| Search | S1, the form, date picker, autocomplete | When S1 opens |
| Results | S2, cards, booking | When S2 opens, or in the background when S1 is idle |
| Shared code | Search rules, address, formats, notice, icons | With the first part that uses it |

- The background load means that "Search flights" waits for the search only. It uses the router's own preloading.
- The size of 500 kB counts everything the frontend sends until the background load ends, so S2 is included.
- The build fails above 1 MB of start files and warns above 700 kB (today's warning is at 500 kB; the theme and forms need some room).
- Styles stay in their file: the build no longer copies some of them into `index.html`. That copy needs a script the content policy blocks (NFR9.5). The start file is small, so the page does not flash.
- **Font**: one file with Latin letters and the weight axis, declared with `font-display: swap`, so text shows before the font arrives.
- **Icons**: one component with the drawings used (swap, error, information, close, plus, minus, opens in a new tab). See `security-design.md`.

## Serving the files (NFR1.7, NFR16.1)

| Request | Answer | Kept by the browser |
| --- | --- | --- |
| File with a hash in its name | The file | One year, never asked again |
| Other file (`favicon.ico`, license texts) | The file | Asked again each time |
| A name with a file extension that does not exist | `404` | Never |
| `config.json` | Written at start | Never |
| Any other address | `index.html` | Asked again each time |

nginx compresses HTML, scripts, styles, JSON and SVG over 1 kB while sending them, at a middle level. Font files are already compressed. The files are few and small, so nothing is compressed in advance, and the memory limit of 64 MB stays.

## Showing results (NFR1.1, NFR1.2)

- The answer is kept once, as received. The page keeps a number, "cards shown", and draws only that many cards.
- "Show more" raises the number by 20. The cards already there are not drawn again, because each is recognized by its offer ID.
- Texts of a card (times, stops, h3) are worked out when the card is first drawn, not for the whole list.
- There is no virtual scrolling: it makes keyboard use and screen readers harder, and 200 cards at most do not need it.

## Asking the API (NFR1.3, NFR1.4, NFR17.1)

| Call | Started by | When a newer one starts | Ends |
| --- | --- | --- | --- |
| Suggestions | 250 ms after the last key, from 2 characters | The old one is cancelled | Answer or 10 s |
| Search | Opening S2, "Try again", "Search again" | The old one is cancelled in the page | Answer or 10 s; leaving S2 cancels it |
| Link | A press on a card that is not already asking | Runs beside others | Answer or 10 s; leaving S2 does not cancel it |

Cancelling a search in the page does not undo a provider call already made. Its result is stored by `search-service`, so asking again within 30 minutes costs nothing.

The 2 s message uses its own timer, which starts with the search and stops with it. All clocks come from one replaceable source, so tests do not wait.

No call has a retry. The one place where calls are made has no retry setting, and a test counts the calls after each kind of failure.

## Failures (NFR13.2)

Each service of the page turns every possible answer into one of a fixed set of outcomes. The pages handle outcomes only, and the compiler reports one that is not handled.

| Service | Outcomes |
| --- | --- |
| Airports | Options, none, unavailable |
| Search | Offers, no flights, paused, refused fields, not reached |
| Link | Link, none, expired, paused, failed |

An answer is checked before use: the parts a page needs must be there and have the right type. An offer that fails the check is left out and the others are shown. If all fail, the outcome is "not reached". An answer or status nobody expected is "not reached" for a search and "failed" for a link.

**A page part that does not load**, for example because the container was replaced by a new version or is down. The start files hold a small fallback page for this. The router's error handling shows it in place of the page that failed, keeps the address the traveler was going to, and does so for both pages. It shows M11 without a reference, because no API call was made, and "Try again" opens that same address from the server, so the search in it is not lost. A failed background load shows nothing; the part is asked for again when it is needed.

## Budgets in the tests

| Measure | Limit | Where |
| --- | --- | --- |
| Answer to 20 cards, 200 offers | 1 s | Playwright, Chromium |
| "Show more", 200 offers | 200 ms | Playwright, Chromium |
| First opening, compressed | 500 kB | Playwright, Chromium |
| Start files, not compressed | 1 MB | Build |
| Whole `e2e.yml` | 20 minutes | Workflow limit |

A time is measured three times and the middle value counts, so one slow moment of a CI machine does not fail the run.
