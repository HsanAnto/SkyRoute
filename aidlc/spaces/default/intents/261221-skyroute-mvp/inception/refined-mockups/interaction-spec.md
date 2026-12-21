# Interaction Specification - SkyRoute MVP

Upstream inputs: `mockups.md` (screens S0 to S7), `ideation/rough-mockups/wireframes.md` and `user-flow.md`, `inception/user-stories/stories.md` (acceptance criteria, defaults D1 to D8), `inception/requirements-analysis/requirements.md`. Answers: `refined-mockups-questions.md` Q1 to Q6. Component format: the team's component specification template.

Breakpoints used below (Q2): mobile < 600 px, tablet 600 to 1023 px, desktop >= 1024 px.

## 1. Interaction patterns

| Pattern | Where | Rule |
| --- | --- | --- |
| Autocomplete | S1 airports | Starts after 2 characters, 250 ms debounce, at most 10 options |
| Steppers in a menu | S1 passengers | Buttons disable at limits; the blocking rule is shown as text |
| Apply-at-once filters | S2 | No "Apply" button on desktop; changes filter immediately |
| Bottom sheet / side drawer | S2 filters on mobile / tablet | Footer button "Show N flights" closes it |
| Progressive disclosure | S2 "Available on N sites" | Expands inside the card (wireframes Q6) |
| Load more | S2 | "Show more" adds 20 cards; focus moves to the first new card |
| Grid with roving focus | S3 seat map | Arrow keys move, Enter or Space picks |
| Auto-advance list | S3 travelers | A pick assigns and moves to the next traveler without a seat (Q4) |
| Confirmation dialog | S3 price change, S7 cancel | Focus trapped; Escape equals the safe choice |
| Timer banner | S5 | Sticky; announced at 2 minutes and at zero only |
| Form lock | S5 expiry | Inputs read-only, values kept |
| Live region | S2 count and status line, S5 timer, S7 status change | `aria-live="polite"` except expiry (`assertive`) |

## 2. Messages

| ID | Where | Text | Action |
| --- | --- | --- | --- |
| M1 | S1 airports, no match | No airports match 'xyz'. | - |
| M2 | S1 airports, failure | Airport suggestions unavailable. Type the 3-letter code. | - |
| M3 | S1 same airports | Choose a different destination. | - |
| M4 | S1 return before departure | Return must be on or after the departure date. | - |
| M5 | S1 date out of range | Choose a date between today and 330 days from today. | - |
| M6 | S1 infants | Each infant needs an adult. | - |
| M7 | S2 loading after 2 s | Still waiting for some sites... | - |
| M8 | S2 empty | No flights found for these dates. Try nearby dates or a different airport. | Change search |
| M9 | S2 empty after filters | No flights match your filters. | Clear all |
| M10 | S2 partial | Some sites did not answer. Showing results from N of M. | - |
| M11 | S2 all failed | We could not reach any flight site right now. Try again in a minute. | Try again |
| M12 | S2 all quota | Flight sites are paused to protect free usage limits. Try again tomorrow. | Change search |
| M13 | S3 conflict | Seat 14C was just taken by someone else. Choose another seat. | - |
| M14 | S3 sold out | This flight is sold out. | Back to results |
| M15 | S3 fare gone | This fare is no longer available. | Back to results |
| M16 | S3 price changed | The price changed from X to Y. | Continue at Y / Back to results |
| M17 | S5 age mismatch | This birth date does not match an adult/child/infant on the travel date. | - |
| M18 | S5 date invalid | Enter a real date, for example 27 3 1990. | - |
| M19 | S5 email | Enter a valid email address. | - |
| M20 | S5 declined | The test card was declined. Try another test card. N tries left. | - |
| M21 | S5 third decline | Booking cancelled: the payment was declined 3 times. Your seats were released. | Search again |
| M22 | S5 timeout | We are still waiting for the payment answer. You have not been charged twice. | Try again |
| M23 | S5 not test card | This is not a test card. | - |
| M24 | S5 expired | Your 10 minutes ran out and the seats were released. | Choose seats again |
| M25 | S5 system error | We could not finish the payment. You have not been charged. Try again. | Try again |
| M26 | S6 slow | Payment went through but confirmation is taking longer than usual. Check My bookings in a minute. | Go to my bookings |
| M27 | S7 empty | You have no bookings yet. | Search flights |
| M28 | S7 already cancelled | This booking is already cancelled. | - |
| M29 | S7 load error | We could not load your bookings. Try again. | Try again |

Messages M1 to M6, M17 to M19 and M23 sit under their field with `aria-describedby`; the rest are page-level.

## 3. Component specifications

### AirportField

| Field | Value |
|---|---|
| Component | AirportField |
| Description | Airport autocomplete for From and To |
| Category | input |

| State | Description | Trigger |
|---|---|---|
| default | Label and empty input | page load |
| focus | Outline 2 px, options closed until 2 characters | Tab / click |
| loading | "Searching airports..." as the only option | request in flight |
| populated | Up to 10 options | answer received |
| empty | M1 | no match |
| error | M2; free text of 3 letters accepted | request failed |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| label | string | yes | - | "From" or "To" |
| value | Airport \| null | no | null | Selected airport |
| exclude | string | no | - | Code of the other field, for M3 |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Full width; options panel full width |
| tablet (600-1023px) | Half width beside the other airport field |
| desktop (>=1024px) | Half width; swap button between |

| Requirement | Implementation |
|---|---|
| ARIA role | combobox with listbox (MatAutocomplete) |
| Keyboard interaction | Arrow keys move, Enter picks, Escape closes |
| Label / aria-label | Visible label |
| Contrast ratio | WCAG AA (4.5:1 text, 3:1 UI components) |
| Screen reader | "10 airports found" announced; option read as "Bogota, El Dorado, BOG, Colombia" |
| Focus management | Stays in the input after picking |

```
<sr-airport-field label="From" [exclude]="to.code" (picked)="setFrom($event)" />
```

### PassengerPicker

| Field | Value |
|---|---|
| Component | PassengerPicker |
| Description | Adults, children and infants counts |
| Category | input |

| State | Description | Trigger |
|---|---|---|
| default | Summary "1 adult" | page load |
| open | Menu with three steppers and Done | click / Enter |
| disabled step | Minus or plus disabled at a limit, with M6 or "Up to 9 passengers." | limit reached |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| value | {adults, children, infants} | yes | {1,0,0} | Counts |
| max | number | no | 9 | Total limit (FR3.7) |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Opens as a bottom sheet |
| tablet (600-1023px) | Menu under the field |
| desktop (>=1024px) | Menu under the field |

| Requirement | Implementation |
|---|---|
| ARIA role | button opening a dialog; steppers are buttons |
| Keyboard interaction | Tab between steppers; Enter/Space press; Escape closes |
| Label / aria-label | "Add adult", "Remove adult"; group labelled "Adults, 12 and over" |
| Contrast ratio | WCAG AA |
| Screen reader | New count announced: "2 adults" |
| Focus management | Back to the field on close |

```
<sr-passenger-picker [(value)]="passengers" />
```

### ProviderStatusStrip

| Field | Value |
|---|---|
| Component | ProviderStatusStrip |
| Description | One read-only chip per provider plus the partial line |
| Category | feedback |

| State | Description | Trigger |
|---|---|---|
| loading | Every chip "searching..." with a spinner icon | search started |
| populated | Chip per status: ok, cached, quota used up, error, timed out | answer received |
| partial | Adds M10 below | status PARTIAL |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| providers | ProviderStatus[] | yes | - | Name and status from the search answer |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Scrolls sideways |
| tablet (600-1023px) | One row, wraps |
| desktop (>=1024px) | One row |

| Requirement | Implementation |
|---|---|
| ARIA role | list of items (not buttons) |
| Keyboard interaction | Not focusable |
| Label / aria-label | Each item "SkyRoute Air: error"; icons aria-hidden |
| Contrast ratio | WCAG AA; icon plus word, never color alone |
| Screen reader | M10 announced once in the polite region with the result count |
| Focus management | None |

```
<sr-provider-status-strip [providers]="result.providers" />
```

### OfferCard

| Field | Value |
|---|---|
| Component | OfferCard |
| Description | One itinerary with slices, tags, price and action |
| Category | display |

| State | Description | Trigger |
|---|---|---|
| default | Collapsed | render |
| expanded | "Available on N sites" list open | toggle |
| hover | Elevation raised | mouseover |
| focus | Outline on the card heading link and buttons | Tab |
| disabled action | "Link unavailable" | no deep link |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| offer | Offer | yes | - | Grouped offer with sources |
| tags | ("CHEAPEST" \| "FASTEST" \| "BEST")[] | no | [] | Text tags |
| travelers | number | yes | - | For "total, N travelers" |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Price and action under the slices |
| tablet (600-1023px) | Price right-aligned |
| desktop (>=1024px) | Price column on the right |

| Requirement | Implementation |
|---|---|
| ARIA role | article with h3 "Iberia, 15:35 to 07:45 next day, nonstop, USD 1,250.00" |
| Keyboard interaction | Tab to tags-free heading, toggle, then action buttons |
| Label / aria-label | "Book on Ignav, opens in a new tab"; toggle has aria-expanded |
| Contrast ratio | WCAG AA |
| Screen reader | "+1" read as "next day"; "approx." read as "approximately" |
| Focus management | Expanding keeps focus on the toggle |

```
<sr-offer-card [offer]="o" [tags]="tagsFor(o)" [travelers]="3" (selectSeat)="open(o)" />
```

### SeatMap with TravelerList

| Field | Value |
|---|---|
| Component | SeatMap |
| Description | Seat grid per flight with an active-traveler list |
| Category | input |

| State | Description | Trigger |
|---|---|---|
| loading | Skeleton grid | page load |
| default | Free, taken, not available, assigned seats | data loaded |
| focus | Roving focus on one seat | arrow keys |
| assigned | Seat shows traveler number | pick |
| error | "We could not load the seat map. Try again." | load failed |
| empty | M14 | sold out |
| conflict | M13, map refreshed | 409 on hold |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| flights | FlightSeatMap[] | yes | - | One per flight of the offer |
| travelers | Traveler[] | yes | - | Seated travelers in order; infants listed with their adult |
| assignments | Map | no | empty | Traveler and flight to seat |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Traveler chips above; bottom bar with total and Confirm; 44 px seats |
| tablet (600-1023px) | Summary under the map |
| desktop (>=1024px) | Summary panel on the right |

| Requirement | Implementation |
|---|---|
| ARIA role | grid; each seat a gridcell containing a button; flights as tabs |
| Keyboard interaction | Arrows move, Home/End row ends, Enter/Space pick; taken seats focusable but not pickable |
| Label / aria-label | "Row 14, seat C, window, free, plus USD 20" |
| Contrast ratio | WCAG AA; symbol and pattern per state |
| Screen reader | After a pick: "Seat 14C for Adult 1. Now choosing for Adult 2." |
| Focus management | After the last traveler of a flight, focus moves to the next flight tab, then to Confirm seats |

```
<sr-seat-map [flights]="maps" [travelers]="travelers" [(assignments)]="seats" />
```

### HoldTimer

| Field | Value |
|---|---|
| Component | HoldTimer |
| Description | Sticky countdown of the seat hold |
| Category | feedback |

| State | Description | Trigger |
|---|---|---|
| running | "Seats kept for 09:41" | hold active |
| warning | Adds "2 minutes left" text and icon | 2:00 left |
| expired | M24, form locked | 0:00 or server says EXPIRED |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| expiresAt | ISO-8601 instant | yes | - | From the hold answer; the client never extends it |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Pinned at top, one line |
| tablet (600-1023px) | Pinned at top |
| desktop (>=1024px) | Pinned at top with seat list |

| Requirement | Implementation |
|---|---|
| ARIA role | timer (not live every second) plus a separate status region |
| Keyboard interaction | Not focusable |
| Label / aria-label | "Time left to finish booking" |
| Contrast ratio | WCAG AA; warning uses icon and words |
| Screen reader | Announced only at 2 minutes (polite) and at expiry (assertive) |
| Focus management | On expiry, focus moves to M24 heading |

```
<sr-hold-timer [expiresAt]="booking.holdExpiresAt" (expired)="lock()" />
```

### BirthDateField

| Field | Value |
|---|---|
| Component | BirthDateField |
| Description | Day, month and year inputs (Q5) |
| Category | input |

| State | Description | Trigger |
|---|---|---|
| default | Three empty inputs under a hint | render |
| error | M17 or M18 under the group; group outlined | blur of the year field or submit |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| travelerType | "ADULT" \| "CHILD" \| "INFANT" | yes | - | For the age check (D3) |
| lastFlightDate | date | yes | - | Age reference date |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Three inputs in one row, numeric keyboard |
| tablet (600-1023px) | Same |
| desktop (>=1024px) | Same |

| Requirement | Implementation |
|---|---|
| ARIA role | fieldset with legend "Date of birth" |
| Keyboard interaction | Tab between inputs; no auto-advance |
| Label / aria-label | "Day", "Month", "Year"; hint linked by aria-describedby |
| Contrast ratio | WCAG AA |
| Screen reader | Error read with the legend |
| Focus management | On submit error, focus to the first input of the group |

```
<sr-birth-date [travelerType]="'CHILD'" [lastFlightDate]="lastDate" formControlName="birthDate" />
```

### PayButton

| Field | Value |
|---|---|
| Component | PayButton |
| Description | Pays once per Idempotency-Key |
| Category | input |

| State | Description | Trigger |
|---|---|---|
| default | "Pay USD 2,700.00" | form valid |
| loading | "Paying...", disabled, form read-only | request in flight |
| disabled | Disabled with reason | hold expired |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| amount | Money | yes | - | Total |
| idempotencyKey | string | yes | - | Created once per attempt; reused by Try again after a timeout |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Full width under the total bar |
| tablet (600-1023px) | Right-aligned |
| desktop (>=1024px) | Right-aligned |

| Requirement | Implementation |
|---|---|
| ARIA role | button; aria-busy while paying |
| Keyboard interaction | Enter/Space |
| Label / aria-label | Visible text |
| Contrast ratio | WCAG AA |
| Screen reader | "Paying" announced; result message announced |
| Focus management | On decline, focus to card number |

```
<sr-pay-button [amount]="total" [idempotencyKey]="key" (pay)="pay()" />
```

### CancelBookingDialog

| Field | Value |
|---|---|
| Component | CancelBookingDialog |
| Description | Confirms a cancellation |
| Category | feedback |

| State | Description | Trigger |
|---|---|---|
| open | Text names code and seats | Cancel pressed |
| loading | "Cancelling..." | confirm pressed |
| error | M28 or a retry message | API error |

| Prop | Type | Required | Default | Description |
|---|---|---|---|---|
| booking | BookingSummary | yes | - | Code and seats |

| Breakpoint | Behaviour |
|---|---|
| mobile (<600px) | Full-width dialog, buttons stacked |
| tablet (600-1023px) | Centered dialog |
| desktop (>=1024px) | Centered dialog |

| Requirement | Implementation |
|---|---|
| ARIA role | alertdialog |
| Keyboard interaction | Tab trapped; Escape = Keep booking |
| Label / aria-label | Title "Cancel booking K7Q2ZP?" |
| Contrast ratio | WCAG AA |
| Screen reader | Title and description read on open; new status announced after |
| Focus management | Opens on Keep booking; returns to the row's status after closing |

```
<sr-cancel-booking-dialog [booking]="b" (confirmed)="cancel(b)" />
```

## 4. Flow-level transitions

| From | Event | To | Focus |
| --- | --- | --- | --- |
| S1 | Search submitted, valid | S2 (address holds the search) | h1 of S2 |
| S2 | Select seat (SkyRoute Air) | S3 | h1 of S3 |
| S2 | Book on site | Provider tab | stays on button |
| S3 | Confirm seats, signed out | S4, then back to S3 and hold requested | first traveler |
| S3 | Hold succeeded | S5 | First name of traveler 1 |
| S5 | Payment approved | S6 | h1 of S6 |
| S5 | Hold expired, Choose seats again | S3 with seats cleared | first traveler |
| S7 | Cancel confirmed | S7 row updated | row status |

## Assumptions & Open Questions

- The client timer runs from the server's `expiresAt`; the server stays the authority (FR10.4).
- Cancel during payment is disabled in the UI; the API answer for that case is left to Functional Design (story review R-01, accepted as risk).
