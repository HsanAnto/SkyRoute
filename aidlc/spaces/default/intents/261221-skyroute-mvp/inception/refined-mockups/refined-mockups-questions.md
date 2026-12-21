# Refined Mockups - Questions

Inputs read: `ideation/rough-mockups/wireframes.md` (screens S1 to S7, states, phone layouts), `ideation/rough-mockups/user-flow.md`, `inception/user-stories/stories.md` (US1.1 to US4.14, defaults D1 to D8), `inception/requirements-analysis/requirements.md`, `inception/practices-discovery/team-practices.md` (Angular Material, axe in CI, Vitest).

Already settled upstream and not asked again: Angular Material components, desktop first and usable on a phone, WCAG 2.1 AA with axe in CI, status never shown by color alone, English UI, screen states per wireframe, the 4 s search deadline (so results arrive in one answer, not one provider at a time; streaming is phase 4).

## Q1. [Designer] Visual style

A. Angular Material 3 with one SkyRoute theme: a sky-blue primary, a warm accent for the "Cheapest" and "Fastest" tags, light mode only
B. The same theme with light and dark modes, following the system setting
C. Plain Angular Material default theme, no custom colors
D. Not yet defined
X. Other (please specify)

[Answer]: B. The same theme with light and dark modes, following the system setting

## Q2. [Designer] Screen-size breakpoints

A. Angular Material's own sizes: phone under 600 px (one column, filters in a bottom sheet), tablet 600 to 1023 px (one column, filters in a side drawer), desktop 1024 px and up (filters in a left column)
B. Only two layouts: phone under 768 px and desktop 768 px and up
C. Not yet defined
X. Other (please specify)

[Answer]: A. Angular Material's own sizes: phone under 600 px (one column, filters in a bottom sheet), tablet 600 to 1023 px (one column, filters in a side drawer), desktop 1024 px and up (filters in a left column)

## Q3. [Designer] The 10-minute seat hold and the WCAG time-limit rule

WCAG 2.1 asks that time limits can be extended, unless the limit is essential. A seat hold protects seats for other travelers, so it can count as essential.

A. Treat it as essential: no extension; the countdown is always visible, "2 minutes left" is announced, and typed data is kept when time runs out (as in the wireframes). Record the reason in the accessibility checklist
B. Offer one extension: at 2 minutes left a "Keep my seats 5 more minutes" button appears once (this changes requirement FR10.4)
C. Not yet defined
X. Other (please specify)

[Answer]: A. Treat it as essential: no extension; the countdown is always visible, "2 minutes left" is announced, and typed data is kept when time runs out (as in the wireframes). Record the reason in the accessibility checklist

## Q4. [Designer] Choosing seats for several passengers

A. A passenger list beside the map: the first passenger is active, picking a seat assigns it and moves to the next passenger; clicking a passenger makes them active again to change their seat. Infants have no seat and are shown as "on the lap of Adult 1" (each infant is paired with a different adult)
B. The traveler picks any free seats up to the number needed, then assigns them to passengers at checkout
C. Not yet defined
X. Other (please specify)

[Answer]: A. A passenger list beside the map: the first passenger is active, picking a seat assigns it and moves to the next passenger; clicking a passenger makes them active again to change their seat. Infants have no seat and are shown as "on the lap of Adult 1" (each infant is paired with a different adult)

## Q5. [Designer] Date of birth field at checkout

A. Three small fields (day, month, year) with the hint "For example 27 3 1990": easiest to type and to read aloud, no calendar to page back through decades
B. One Angular Material date picker with a calendar
C. Not yet defined
X. Other (please specify)

[Answer]: A. Three small fields (day, month, year) with the hint "For example 27 3 1990": easiest to type and to read aloud, no calendar to page back through decades

## Q6. [Designer] Dates, times and prices on screen

A. Dates as "10 Mar 2027", times in 24-hour local airport time ("15:35", "+1" for next day), prices as code then amount ("USD 1,250.00", "COP 4,980,000"), the same for every currency
B. Use the browser's locale for dates, times and number formats
C. Not yet defined
X. Other (please specify)

[Answer]: A. Dates as "10 Mar 2027", times in 24-hour local airport time ("15:35", "+1" for next day), prices as code then amount ("USD 1,250.00", "COP 4,980,000"), the same for every currency

## Consolidated Summary Confirmation

- Visual style: Angular Material 3 with one SkyRoute theme (sky-blue primary, warm accent for the "Cheapest" and "Fastest" tags) in light and dark modes, following the system setting; both modes meet WCAG AA contrast.
- Breakpoints: phone under 600 px (one column, filters in a bottom sheet), tablet 600 to 1023 px (one column, filters in a side drawer), desktop 1024 px and up (filters in a left column).
- Seat hold: treated as an essential time limit with no extension; countdown always visible, "2 minutes left" announced once, typed data kept on expiry; the reason is recorded in the accessibility checklist.
- Several passengers: a passenger list beside the seat map; picking a seat assigns it to the active passenger and moves to the next; clicking a passenger reselects them; infants have no seat and show "on the lap of Adult 1", one infant per adult.
- Date of birth: three fields (day, month, year) with the hint "For example 27 3 1990".
- Formats: "10 Mar 2027", 24-hour local airport time with "+1", prices as "USD 1,250.00" for every currency.
- Kept from upstream: English UI, screens S1 to S7 and their states, results shown once the whole search answers (within 4 s), status never by color alone, axe in CI.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
