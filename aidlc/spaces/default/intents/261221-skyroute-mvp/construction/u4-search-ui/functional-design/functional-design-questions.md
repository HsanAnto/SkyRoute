# Functional Design - u4-search-ui - Questions

Inputs read: `inception/units-generation/unit-of-work.md` (U4), `unit-of-work-story-map.md` (US2.1 to US2.6), `inception/user-stories/stories.md` (AC2.1.1 to AC2.6.5, defaults D1, D4, D8), `inception/requirements-analysis/requirements.md` (FR2, FR3, FR4.6, FR6, FR7.1, NFR14), `inception/domain-design/components.md` (WebApp), `inception/contract-design/contract-summary.md` (C1, C8) and the built contract `contracts/openapi/public-search.yaml`, `inception/refined-mockups/` (S1, S2, messages, theme, accessibility), `ideation/rough-mockups/` (wireframes, answers), `inception/delivery-planning/bolt-plan.md` (B4), U3's notes for U4, and the phase 0 frontend.

Already settled and not asked again:
- The home page is the search form; results have their own page whose address holds the search (rough mockups Q3).
- Phase 1 shows the header line, the cards, "Book on Ignav" and "Show more". Tags, filters, sorting and the site status strip are phase 2 (wireframes, U8).
- One press on "Book on Ignav" opens the link in a new tab (AC2.4.1), and the link is asked for at that moment (U3 Q1).
- Messages M1 to M8, M11 and M12, the formats, the breakpoints and the theme colors (refined mockups).

## Q1. [Designer] What "Change search" does on the results page

The first mockups describe "a compact form on top" of the results. The refined ones show one summary line with a "Change search" button and do not say what the button does.

A. It opens the search page with every field already filled in. One form to build and learn; the results leave the screen while the traveler edits, and Back returns to them
B. It opens the form in place, above the results, which stay visible until the new search starts. Quicker to compare, but the same form must also work in a compact layout on every screen size
X. Other (please specify)

[Answer]: A. It opens the search page with every field already filled in. One form to build and learn; the results leave the screen while the traveler edits, and Back returns to them

## Q2. [Designer] What the traveler sees while the Ignav link is looked up

The lookup can take up to 5 seconds. Browsers may block a tab that is opened only after waiting.

A. The new tab opens at once with a short SkyRoute message ("Getting your link from Ignav...") and then goes to Ignav. If there is no link, the tab closes and the reason shows on the card
B. The traveler stays on the results while the button says "Getting your link...". The tab opens when the link arrives; if the browser blocks it, the button becomes "Open Ignav" and needs a second press
X. Other (please specify)

[Answer]: A. The new tab opens at once with a short SkyRoute message ("Getting your link from Ignav...") and then goes to Ignav. If there is no link, the tab closes and the reason shows on the card

## Q3. [Operations engineer] Where the correlation ID is shown once the skeleton page is gone

The search page replaces the skeleton page, which is the only place that shows the correlation ID used to find a trace in Jaeger.

A. Only with an error, as "Reference: <ID>" under the message. A normal page stays clean; for a successful search the ID is in the browser's network tools
B. Always, in small text at the end of the results and under every error. Handy for demos, but it means nothing to a traveler
C. Nowhere on the page
X. Other (please specify)

[Answer]: A. Only with an error, as "Reference: <ID>" under the message. A normal page stays clean; for a successful search the ID is in the browser's network tools

## Ambiguity check

- Q1 and AC2.3.5: Back, a reload or a shared address runs the same search again. Within 30 minutes it is answered from the stored result and uses no Ignav call.
- Q2 and AC2.4.1: the tab opens in the press itself, so it is still one press. A traveler who blocks all new tabs still gets the link, as text to press on the card.
- Q3 and AC1.3.2: finding a trace by its ID still works through the browser's network tools, the logs and `scripts/verify.sh`.
- No contradictions between the answers.

## Consolidated Summary Confirmation

- Change search: opens the search page with every field filled in; Back returns to the results (Q1).
- Book on Ignav: a new tab opens at once with "Getting your link from Ignav..." and then goes to Ignav. Without a link it closes and the card says why: "Link unavailable", paused by the usage limits, expired (with "Search again"), or failed (press again) (Q2).
- Correlation ID: shown as "Reference: <ID>" under error messages only (Q3).
- Form at first: round trip, departure today, return empty, 1 adult, Economy, USD, no airports.
- Airports: the traveler picks from the list; an exact 3-letter code from the list is taken without picking. Other text shows "Choose an airport from the list." If suggestions fail, any 3-letter code is accepted and the search checks it.
- Dates: from today to 330 days ahead; the return is on or after the departure and is not asked for one way.
- Address: holds every field of the search. If it is incomplete or no longer valid (an old shared link, for example), or the API refuses a field, the search page opens with the valid values and a message on each wrong field.
- Results: 20 cards, then "Show more"; cheapest first, as the API orders them. A small line says prices can change on the provider's site.
- Every failure to search (no site answered, time-out, no network) shows "We could not reach any flight site right now. Try again in a minute." with "Try again".
- Look: this Unit applies the approved SkyRoute colors, and bundles the font and icons, because phase 0 used Angular Material's default colors.
- The skeleton page is removed. The Playwright search test runs in `e2e.yml` and stops when real Ignav calls are on.
- Not in this Unit: tags, filters, sorting, the site status strip and "Available on N sites" (U8).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
