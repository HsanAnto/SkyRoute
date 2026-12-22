# Performance Requirements - u4-search-ui

Inputs: `construction/u4-search-ui/functional-design/functional-spec.md` and `frontend-components.md`, `inception/requirements-analysis/requirements.md` (NFR1, NFR2, NFR12 to NFR14, NFR16), `inception/contract-design/contract-summary.md` (C1), `nfr-requirements-questions.md`. This Unit has no `rules.md`: its rules R1 to R9 are in `functional-spec.md`.

A `ui` Unit has no scalability, reliability or observability file. What the pages need in those areas is here and in `security-requirements.md`.

## Time

The time of a search or a link belongs to `search-service` and `provider-ignav`: at most 4.8 s and 4.5 s (U3). The page adds its own work and tells the traveler what is happening.

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR1.1 | The first 20 cards are visible within 1 s of the search answer arriving, also with 200 offers | Playwright on the Compose stack with the stand-in's BOG to GRU answer, in Chromium |
| NFR1.2 | "Show more" shows the next 20 cards within 200 ms with 200 offers loaded. Only the cards shown are in the page | Same test; component test counts the cards |
| NFR1.3 | "Still waiting for some sites..." appears 2 s after the search starts, and a search or link with no answer ends at 10 s with its message | Component tests with a controlled clock |
| NFR1.4 | Suggestions are asked for 250 ms after the last key, and an answer that is no longer the latest changes nothing | Component test with two answers in the wrong order |
| NFR2.1 | A repeated search shows its cards within 1.3 s of the press at p95: 300 ms for the stored answer (NFR2) and the 1 s of NFR1.1 | Follows from both; not measured separately |

NFR1.1 and NFR1.2 are measured in CI, whose machines are slower than the owner's laptop, so passing there is enough.

## Size

Measured on 2026-12-22: the phase 0 page is about 385 kB of scripts and styles, and would be about 117 kB compressed. The web server does not compress today.

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR1.5 | Opening the search page with an empty cache downloads at most 500 kB, compressed, with everything it needs: scripts, styles, fonts, icons | Playwright adds up the bytes received from the frontend container |
| NFR1.6 | The scripts and styles needed at start stay under 1 MB before compression. The search and results pages are loaded on their own | The size limit in `angular.json`, which fails the build |
| NFR1.7 | Text files are sent compressed. Files with a content hash in their name are kept by the browser for a year; `index.html` and `config.json` are always checked again, and a "not found" answer is never kept | Check of the response headers of the container |
| NFR1.8 | No file comes from another site | Same Playwright test: the only origins contacted are the frontend, the gateway and the Collector |

## Requests

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR17.1 | One search request for each opening of the results page or press of "Try again" or "Search again"; one link request for each press of "Book on Ignav". Nothing is repeated without a press | Component tests that count requests, also after a failure |
| NFR17.2 | The Playwright tests stop before the first search when real Ignav calls are on or the mode cannot be read, using `scripts/require-stand-in.sh` | Run with the mode on, off and unreadable; the existing test of the script |

## Accessibility

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR14.1 | axe reports no serious or critical violation on the search page, the search page with errors, the open passenger panel, the results page with cards and the empty results page, in light and dark mode | Playwright with axe in CI, Chromium |
| NFR14.2 | A traveler can search, read results, show more and book with the keyboard alone, with focus always visible | Playwright test that uses no mouse, in Chromium and Firefox |
| NFR14.3 | Every announcement listed in `functional-spec.md` (Accessibility) is made once | Component tests; NVDA check at the phase 1 review |
| NFR14.4 | At 320 px wide and at 200% zoom neither page scrolls sideways | Playwright at 320 px; zoom by hand at the phase 1 review |
| NFR14.5 | No state is shown by color alone: every field error, notice, disabled button and converted price has its own words | Component tests find each one by its text; check in grayscale at the phase 1 review |

## Browsers and quality

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR12.1 | The search flow works in the current Chromium and Firefox that Playwright installs. Safari is not checked, and the frontend README says so | `e2e.yml` on every pull request |
| NFR12.2 | At least 70% of the frontend's lines are covered, and at least 80% of the search rules, the address and the formats | Limits in the Vitest configuration, which fail `ci-frontend.yml` |
| NFR12.3 | No blocking SonarCloud issue; ESLint and Prettier clean | `sonar.yml`, `ci-frontend.yml` |
| NFR12.4 | `e2e.yml` still ends inside its 20-minute limit with the Playwright tests | The workflow run of the pull request |

## Running it

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR13.1 | The pages start with `docker compose --profile apps up` and need no new container. The frontend README describes the pages, the tests and how to run them | Pull request review |
| NFR13.2 | When the gateway, `search-service`, Redis or Ignav is down, both pages still open and show their message (M2, M11, M36 or M38), never a blank page | Component tests for each failed answer |
| NFR16.1 | The frontend container stays inside its 64 MB limit with compression on | `scripts/verify.sh` memory check |
