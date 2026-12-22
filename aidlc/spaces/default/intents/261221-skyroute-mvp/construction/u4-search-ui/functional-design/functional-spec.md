# Functional Specification - u4-search-ui

Unit U4 implements the pages of stories US2.1 to US2.6 of `inception/user-stories/stories.md`. Inputs: `inception/units-generation/unit-of-work.md`, `inception/units-generation/unit-of-work-story-map.md`, `inception/requirements-analysis/requirements.md`, `inception/domain-design/components.md` (WebApp), `inception/contract-design/contract-summary.md` (C1, C8), the built contract `contracts/openapi/public-search.yaml`, `inception/refined-mockups/` (S1, S2, messages, formats, accessibility) and `functional-design-questions.md` Q1 to Q3.

This Unit has no data of its own, so there is no `entities.md` or `rules.md`: this file is the source of truth for workflows, states and rules. `frontend-components.md` says which component does what.

## Purpose

Let a traveler search flights, read the results and continue on Ignav's site. The search page S1 replaces the phase 0 skeleton check page. The results page S2 is built in its phase 1 form.

Not in this Unit: tags, filters, sorting, the site status strip, "Available on N sites" and the partial-results line (U8, phase 2); "Select seat" and sign-in (phase 3).

## Participants

| Participant | Role |
| --- | --- |
| Traveler | Fills in the form, reads results, presses "Book on Ignav" |
| Search page (S1) | Form, checks and messages |
| Results page (S2) | Runs the search in its address and shows the outcome |
| Waiting tab | New tab opened by the press while the link is looked up |
| Public API, through the gateway | `GET /airports`, `POST /searches`, `POST /offers/{offerId}/booking-link` (C1) |

`GET /offers/{offerId}` is not used: the search answer already holds everything a card shows.

## Workflows

### WF1. Choose an airport (US2.1)

1. The traveler types in From or To. Under 2 characters (spaces at the ends do not count) nothing is asked and nothing is shown. The field takes at most 60 characters.
2. 250 ms after the last key, the page asks for suggestions and shows "Searching airports...".
3. Up to 10 options appear in the order received, for example "Bogota - El Dorado (BOG), Colombia". An empty answer shows M1 with the text typed. A failure shows M2.
4. Only the answer to the latest text is used. An answer that arrives late is dropped.
5. Picking an option fills the field with "Bogota (BOG)". Editing that text removes the choice.
6. On leaving the field without picking, the text is settled by this table. If its suggestions are still on the way, the field waits for them and shows no error meanwhile.

| Text in the field | Suggestions | Result |
| --- | --- | --- |
| Exactly 3 letters, any case | Answered, and one has that code | That airport is chosen |
| Exactly 3 letters, any case | Failed | The code in capitals is accepted; the search checks it |
| Anything else, or empty | Any | Nothing is chosen; M30 |

A failure is not remembered: the next text typed asks again.

### WF2. Fill in and send the form (US2.2, US2.5)

1. With no search in its address, S1 starts with round trip, departure today, no return date, 1 adult, Economy, USD and no airports.
2. "One way" hides the return date and leaves it out of the search. Its value is kept in case the traveler switches back.
3. The swap button exchanges From and To, chosen or not. Focus stays on the button and the new values are announced.
4. The passenger panel changes the counts at once. A minus or plus that would break a rule is disabled, and the rule is shown as text (R3).
5. A field is checked when the traveler leaves it, and all fields on "Search flights". A message disappears when its field becomes valid.
6. If any field is wrong, nothing is sent and focus goes to the first wrong field in page order.
7. If a text in From or To is still being settled (WF1 step 6), the press waits for it, then continues from step 5. A second press meanwhile does nothing.
8. If all is valid, S2 opens with the search in its address (R4) and focus on its h1.

### WF3. Open a page with a search in its address (US2.3, Q1)

S1 and S2 read the same parameters and check them with the same rules (R1 to R4).

1. S2, everything valid: the search runs (WF4). This is the same for a new search, a reload, Back and a shared address.
2. S2, something missing or not valid: S1 opens in its place with the same parameters. The browser's Back does not return to the bad address.
3. S1 with parameters: valid values are filled in. A missing or wrong airport or date stays empty with its own message. Missing or wrong passengers, cabin or currency take the starting value with M31. If there was any message, M32 is shown above the form.
4. S1 asks for the name of each airport code by searching for the code. If the exact code is not in the answer, the field keeps the code as text with M30. If the request fails, the code alone is shown and accepted.
5. "Change search" on S2 opens S1 with the parameters of S2. Back returns to S2, which runs the search again.
6. When S1 opens with M32 or M33, focus goes to that notice, so it is read first. Otherwise focus goes to the h1, except on the first page opened, where the browser decides.

### WF4. Search and show the outcome (US2.3, US2.6)

1. S2 shows the header line and three placeholder cards, and announces "Searching flights".
2. It sends one `POST /searches`. After 2 s without an answer it also shows M7.
3. The answer decides what is shown:

| Answer | Shown |
| --- | --- |
| `200` with offers | The count, for example "42 flights" or "1 flight", and the first 20 cards |
| `200` without offers, every provider `SKIPPED_QUOTA` | M12 with "Change search" |
| `200` without offers, any other case | M8 with "Change search" |
| `400` naming fields | S1 opens in place of S2 with the search filled in and the messages of R5 |
| `400` naming no field the page knows | S1 opens the same way, with M33 above the form |
| Any other status, an unreadable answer, no network, or no answer in 10 s | M11 with "Try again" |

   After a `400`, S2 hands S1 the refused fields and the correlation ID together with the move, not in the address. They are used once: a reload of S1 shows only what its own checks find. The message on a refused field stays until its value changes, and until then the form is not sent. M33 disappears with the next press of "Search flights".
4. "Try again" runs the same search again from step 1 and moves focus to the h1. The page never repeats a search by itself.
5. Leaving S2, or starting another search on it, drops the answer still on the way.

### WF5. Read the results (US2.3, US2.5)

1. Cards keep the order of the answer: cheapest first in phase 1.
2. "Show more (20 of 42 shown)" adds the next 20 and moves focus to the first new card. When all are shown, the button is gone.
3. Under the count, M34 says that prices can change on the provider's site.

### WF6. Book on Ignav (US2.4, Q2)

What the button does depends on the offer:

| Offer has | Button |
| --- | --- |
| `bookingLink` | A link that opens in a new tab; no request |
| `bookingLinkOnRequest` | Starts the steps below |
| Neither | Disabled, "Link unavailable" |

1. The press itself opens a new tab with M35, before anything is asked. The button then says "Getting your link..." and further presses on it do nothing. Other cards keep working.
2. The page asks for the link once.
3. The answer decides what happens:

| Answer | Waiting tab | Card |
| --- | --- | --- |
| `200` with a link | Goes to the link | Button as before |
| `200`, `available: false` | Closes | Button disabled, "Link unavailable" |
| `410` or `404` | Closes | M37 with "Search again"; button disabled |
| `503 /problems/provider-paused` | Closes | M36; button as before |
| Anything else, no network, or no answer in 10 s | Closes | M38; button as before, so pressing again retries |

4. If the browser blocked the tab, or the traveler closed it, a link that arrives is shown on the card as M39, a link that opens in a new tab.
5. The page does not keep the link after using it. A later press asks again; `search-service` answers a link it has stored without a provider call (U3 BR5.2), and it knows when the link has expired.
6. "Search again" runs the search of the page again, as in WF4 step 4. A message on a card disappears at the next press on that card.
7. A lookup does not belong to the card. If the traveler leaves S2, or searches again, while it runs, it ends normally: the waiting tab goes to its link or closes, within the same 10 s. No message is shown then, because its card is gone.

## States

### Airport field

```mermaid
stateDiagram-v2
  [*] --> Empty
  Empty --> Short: type 1 character
  Short --> Asking: 2 or more characters
  Asking --> Suggested: options received
  Asking --> NoMatch: empty answer
  Asking --> Unavailable: request failed
  Suggested --> Chosen: pick, or leave with an exact code
  Unavailable --> Chosen: leave with 3 letters
  Suggested --> Wrong: leave without a choice
  NoMatch --> Wrong: leave
  Short --> Wrong: leave
  Unavailable --> Wrong: leave with other text
  Suggested --> Asking: edit
  NoMatch --> Asking: edit
  Unavailable --> Asking: edit
  Chosen --> Asking: edit
  Wrong --> Asking: edit
```

Text fallback: typing 2 or more characters moves the field to Asking, which ends in Suggested, NoMatch or Unavailable. Picking an option, or leaving with an accepted code, gives Chosen. Leaving in any other case gives Wrong with M30; leaving an empty field does the same. Any edit starts again: to Asking, to Short with 1 character, or to Empty with none.

### Results page

```mermaid
stateDiagram-v2
  [*] --> Checking
  Checking --> SearchPage: address not valid
  Checking --> Searching: address valid
  Searching --> SearchingSlow: 2 s pass
  Searching --> Results
  Searching --> NoFlights
  Searching --> Paused
  Searching --> Failed
  Searching --> SearchPage: 400
  SearchingSlow --> Results
  SearchingSlow --> NoFlights
  SearchingSlow --> Paused
  SearchingSlow --> Failed
  SearchingSlow --> SearchPage: 400
  Failed --> Searching: Try again
  Results --> Searching: Search again
```

Text fallback: S2 checks its address, then searches. After 2 s the search is only marked as slow. It ends in Results, NoFlights, Paused or Failed, or opens the search page after a 400. "Try again" and "Search again" start a new search.

### Booking button of a card

```mermaid
stateDiagram-v2
  [*] --> Ready
  [*] --> Unavailable: no link and none on request
  Ready --> LookingUp: press
  LookingUp --> Ready: link opened
  LookingUp --> LinkShown: link received, no tab
  LookingUp --> Unavailable: no link exists
  LookingUp --> Expired: 410 or 404
  LookingUp --> Problem: paused or failed
  LinkShown --> LookingUp: press
  Problem --> LookingUp: press
```

Text fallback: a press moves Ready to LookingUp, which ends in Ready, LinkShown, Unavailable, Expired or Problem. LinkShown and Problem accept another press. Unavailable and Expired do not.

## Rules

- **R1 Airports**: From and To are each a chosen airport or an accepted code, and they differ. If they are equal, M3 is shown under To.
- **R2 Dates**: the departure is from today, on the traveler's own calendar, to 330 days ahead. The last day is the earlier of 330 days after the traveler's date and 330 days after the UTC date, so the API never refuses a date the page offers. For a round trip the return is required and is on or after the departure; it has no upper limit of its own, as in the API. "Today" is read each time a date is checked, not once when the page opens. A date can be picked or typed. Typed dates are read only as "10 Mar 2027" (any case) or "2027-03-10". Anything else, such as "03/04/2027", which means different days in different countries, shows M41 and is never guessed. So does a date that does not exist.
- **R3 Passengers**: at least 1 adult, at most 9 in total with children and infants counted, and no more infants than adults. The rule shown is "At least 1 adult.", "Up to 9 passengers." or M6.
- **R4 Address**: `from`, `to`, `depart`, `return` (round trip only), `adults`, `children`, `infants`, `cabin`, `currency`. An address with search parameters and no `return` is a one-way search; with `return` it is a round trip. Values are those of the API. Airport codes are read in any case. Missing `children` or `infants` count as 0. A parameter given twice is wrong. Unknown parameters are ignored. The address never holds an offer, a link or a correlation ID.
- **R5 Fields refused by the API**: the page shows its own text, because the API's text is written for developers.

| Field in the answer | Message |
| --- | --- |
| `origin`, `destination` | M30 (the page has already checked that they differ) |
| `departureDate` | M5 |
| `returnDate` | M4 |
| `passengers` and its parts | The rule of R3 that is broken, or "Up to 9 passengers." |
| `cabin`, `currency` | M31, with the starting value |

- **R6 Correlation ID**: "Reference: <ID>" is shown under M11, M33, M36, M37 and M38, with the ID of the call that failed. It is not shown with field messages, M2, M8 or M12: those are not failures the traveler would report (Q3).
- **R7 Links**: only `https` addresses are opened or shown. Anything else counts as no link. The provider's page gets no access to the SkyRoute tab and is not told which SkyRoute address it came from.
- **R8 Texts from outside**: airport names, airline names and typed text are always shown as plain text.
- **R9 Usage limits**: one press or one page opening makes at most one search request, and one press makes at most one link request. The page never retries by itself, so it cannot spend provider calls unseen.

## Card content

| Part | Rule | Example |
| --- | --- | --- |
| Slices | One line for one way, two for a round trip | |
| Airline | Name of the first segment's airline, or its code when there is no name. Different airlines in a slice are joined with "+" | Iberia + Avianca |
| Times | Departure and arrival at each airport's local time, read as written with no time zone conversion | 15:35 BOG -> 07:45 MAD |
| Day mark | Calendar days between departure and arrival: "+1" is read "next day", "+2" "2 days later", "-1" "previous day" | +1 |
| Duration | From `durationMinutes`, never from the two times | 10h 10m; 45m; 10h |
| Stops | "Nonstop", or the number with the airports where the slice stops | 1 stop (LIS) |
| Price | Currency code and amount, then "total, 1 traveler" or "total, 3 travelers" | USD 1,250.00 |
| Converted price | "approx.", read as "approximately" | EUR 1,149.90 approx. |

Amounts are formatted from the decimal text, never as floating-point numbers. USD and EUR show 2 decimals and COP none. A COP amount that does have a fraction other than zero shows it, so nothing is cut off.

If an offer has `sandbox` set to true, the card says "Sandbox". No phase 1 provider sends it.

## Messages

M1 to M12 are defined in `inception/refined-mockups/interaction-spec.md`. This Unit uses M1 to M8, M11 and M12 with their texts unchanged, and adds:

| ID | Where | Text | Action |
| --- | --- | --- | --- |
| M30 | S1 airports | Choose an airport from the list. | - |
| M31 | S1 passengers, cabin, currency | This was missing or not valid, so we set the usual value. | - |
| M32 | S1, above the form | Some details of this search need another look. Check the marked fields. | - |
| M33 | S1, above the form | The search was not accepted. Check the form and try again. | - |
| M34 | S2, under the count | Prices can change on the provider's site. | - |
| M35 | Waiting tab | Getting your link from Ignav... If nothing happens, close this tab and press the button again. | - |
| M36 | S2 card | Booking links are paused to protect free usage limits. Try again tomorrow. | - |
| M37 | S2 card | This offer has expired. Search again to see current prices. | Search again |
| M38 | S2 card | We could not get the link. Try again in a moment. | - |
| M39 | S2 card | Your link is ready. | Open Ignav |
| M40 | S1 dates, empty | Choose a departure date. / Choose a return date. | - |
| M41 | S1 dates, not readable | Enter a date like 10 Mar 2027. | - |

"Ignav" in these texts is the display name of the offer's provider.

## Edge cases settled

| Condition | Behavior |
| --- | --- |
| Tab key pressed right after typing "BOG" | The field waits for the suggestions, then chooses Bogota (WF1 step 6) |
| Departure moved after the return | The return is not changed; M4 shows under it |
| Page left open past midnight | The old date is refused when it is checked (R2) |
| Shared address with a past date | S1 opens with everything else filled in and M5 under the departure |
| Address with a known format but an unknown airport | The API refuses it and S1 opens with M30 |
| Results open for more than 30 minutes | A press shows M37 |
| Same card pressed twice | The second press does nothing while the first is running |
| Two cards pressed one after the other | Each has its own tab and its own state |
| SkyRoute tab closed during a lookup | The waiting tab stays; M35 says what to do |
| Exactly 20 flights | No "Show more" |
| JavaScript address or `http` link from a provider | Counts as no link (R7) |
| Very long airport or airline name | Wraps inside its field or card |

## Accessibility

- The phase 1 gate of `accessibility-checklist.md` applies to S1 and S2 in light and dark mode: P1, P4, O1, O2, R1 and U1 to U5. The passenger panel also meets O4 now, because it is built now.
- Announced politely, once each: on S2 "Searching flights", the number of flights, M7, M8, M12 and M39; in an airport field the number of options ("10 airports found"), M1 and M2; in the passenger panel each new count.
- Announced as errors: M11 and the card messages M36 to M38. M32 and M33 are read because focus goes to them (WF3 step 6).
- The passenger panel is a dialog, not a menu: Tab moves inside it, and it has a name. This replaces `mat-menu` in `design-system-mapping.md`, because a Material menu closes on Tab.
- A button that becomes disabled while it has focus keeps the focus, so the keyboard position is not lost.
- When the waiting tab closes, focus is on the button that opened it.

## Tests

| Level | What it proves |
| --- | --- |
| Vitest, plain functions | R1 to R4 at and past each limit; address to search and back; formats, with no floating-point numbers |
| Vitest with Angular Testing Library | Every row of the WF1, WF4 and WF6 tables, late answers dropped, focus and announcements |
| Playwright on the Compose stack, in `e2e.yml` | Search BOG to MAD from the empty form, by keyboard alone; read the cards; "Show more"; reload; "Change search" and Back; "Book on Ignav" opening the link in a new tab, and "Link unavailable". Provider sites are never opened: the test answers in their place |
| axe | S1, S1 with errors, the open passenger panel, S2 with results and S2 empty, in light and dark mode |

The Playwright tests check first that real Ignav calls are off, with the same check as `scripts/verify.sh` (`scripts/require-stand-in.sh`), and stop if they are on or the check cannot tell.

## Assumptions

- The API accepts every search this page considers valid, except airport codes it does not know.
- Browsers allow a tab opened directly by a press. Where they do not, WF6 step 4 applies.
- A search with no answer in 10 s will not answer: the gateway ends it at 5 s.
