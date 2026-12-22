# NFR Requirements - u4-search-ui - Questions

Inputs read: `construction/u4-search-ui/functional-design/` (`functional-spec.md`, `frontend-components.md` and its review), `inception/requirements-analysis/requirements.md` (NFR1 to NFR17), `inception/contract-design/contract-summary.md` (C1, C8), `docs/06-non-functional-requirements.md`, the quality requirements of U1 to U3 that touch the page, `ci-frontend.yml`, `e2e.yml`, and the current frontend with its web server settings.

Already settled and not asked again:
- WCAG 2.1 AA, axe in CI with no serious or critical finding, in light and dark mode (NFR14, accessibility checklist).
- Vitest with Angular Testing Library, and Playwright against the Compose stack in `e2e.yml` (team practices).
- A search answers in at most 5 s, a link press too, and the page gives up at 10 s (U3, U1).
- Tests never make real Ignav calls, and the browser tests stop when real calls are on (U3).
- Compose stays local, so there is no availability target and no alert.

## Q1. [Quality engineer] Which browsers the search test runs in

No document says which browsers SkyRoute supports. The new tab of "Book on Ignav" is the part most likely to differ between them.

A. Chromium and Firefox on every pull request. Covers Chrome, Edge and Firefox, and adds about a minute to `e2e.yml`. Safari is not checked
B. Chromium only. The shortest run, but a problem in Firefox or Safari is found by hand or not at all
C. Chromium, Firefox and WebKit (the engine of Safari). The widest check, with the longest run and the largest downloads
X. Other (please specify)

[Answer]: A. Chromium and Firefox on every pull request. Covers Chrome, Edge and Firefox, and adds about a minute to `e2e.yml`. Safari is not checked

## Q2. [Architect] The eight points of the design review

The review found the design ready and left one major and seven minor points. The major one: the passenger panel is described as a menu, and Angular Material's menu closes on the Tab key, so it could not be used with the keyboard. The minor ones are gaps in the text: how refused fields and the reference reach the search page, who finishes a link lookup when the traveler leaves, missing screen reader announcements, typed date formats, one way in the address, trace names without the offer ID, and a test section.

A. Fix all eight in the design now, so the design and the code plan say the same
B. Leave the design as it is and carry all eight into the code plan
X. Other (please specify)

[Answer]: A. Fix all eight in the design now, so the design and the code plan say the same

## Ambiguity check

- Q1: axe and the size check run in Chromium only, because their result does not depend on the browser.
- Q1: Safari is recorded as not checked, not as supported.
- Q2: the eight corrections are in `functional-spec.md` and `frontend-components.md`. Two of them add something the traveler can see: typed dates are read only as "10 Mar 2027" or "2027-03-10", with the message "Enter a date like 10 Mar 2027.", and the passenger panel is a dialog.
- No contradictions between the answers.

## Consolidated Summary Confirmation

- Browsers: the Playwright search test runs in Chromium and Firefox on every pull request; Safari is not checked (Q1).
- Design fixes: all eight points of the review are corrected in the design (Q2).
- Page size: opening the search page for the first time downloads at most 500 kB, compressed, fonts and icons included. The web server starts compressing files, which it does not do today.
- Speed of the page itself: the first 20 cards show within 1 s of the answer arriving, also with the maximum of 200 offers. Search and link times stay as set in U2 and U3.
- Requests: one search per page opening or press, one link request per press, and no automatic retry.
- Security headers: the web server tells the browser to run only SkyRoute's own scripts and to connect only to the gateway and the trace Collector. Styles added by Angular Material stay allowed.
- Links: only `https`; the provider's page gets no access to the SkyRoute tab and does not learn its address. Links and offer IDs never appear in the page's traces.
- Data: the page stores nothing in the browser (no cookies, no local storage). Texts from providers are always shown as plain text.
- Accessibility: axe finds no serious or critical problem on both pages, in light and dark mode; the whole search works by keyboard.
- Coverage of the frontend, checked in CI: at least 70% of lines overall, and 80% for the search rules, the address and the formats.
- Technology: Angular Signal Forms (stable since Angular 22), Playwright with axe, Roboto Flex as a bundled package, and Material Symbols as single bundled icons. No new ADR.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
