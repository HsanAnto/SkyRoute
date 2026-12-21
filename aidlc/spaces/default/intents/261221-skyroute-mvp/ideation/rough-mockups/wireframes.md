# Wireframes - SkyRoute MVP (low fidelity)

Upstream inputs: `ideation/intent-capture/intent-statement.md` (intent statement: the two kinds of traveler and the phase demos), `ideation/scope-definition/scope-document.md` (scope document: screens in scope, trim candidates), `ideation/scope-definition/intent-backlog.md` (intent backlog: F1-5 to F1-7, F2-5 to F2-9, F3-7 to F3-10). Answers: `rough-mockups-questions.md` Q1 to Q8.

Low-fidelity structure only: boxes, real labels, no colors. Built on Angular Material components. Desktop first; every screen adapts to phone width (see "Phone layout" under each screen).

## Information Architecture

```
SkyRoute
+-- Search (home)                         public
|   +-- Results  /results?from=..&to=..   public, address holds the search
|       +-- Offer details + seat map      public (SkyRoute Air offers only)
|           +-- Sign in / Sign up         asked when a seat is confirmed
|           +-- Checkout (hold countdown) signed in
|               +-- Confirmation          signed in
+-- My bookings                           signed in
    +-- Booking details / Cancel          signed in
```

Global header on every screen: logo (link to Search), "My bookings", and "Sign in" or the user menu ("Sign out"). Footer: "Demo project. Test data only. No real tickets or payments." (intent statement; feasibility answer on data protection)

Every page answers within three clicks of the home page.

---

## S1. Search (home)

```
+--------------------------------------------------------------------------+
| [SkyRoute]                                  My bookings      [Sign in]   |
+--------------------------------------------------------------------------+
|                                                                          |
|   Find the best flight price across airlines and travel sites            |
|                                                                          |
|   ( ) One way   (o) Round trip                                           |
|   +----------------------+  [<->]  +----------------------+              |
|   | From                 |         | To                   |              |
|   | Bogota (BOG)       v |         | Madrid (MAD)       v |              |
|   +----------------------+         +----------------------+              |
|   +-------------+ +-------------+ +-----------------+ +---------------+  |
|   | Depart      | | Return      | | Passengers      | | Cabin         |  |
|   | 10 Mar 2027 | | 24 Mar 2027 | | 1 adult       v | | Economy     v |  |
|   +-------------+ +-------------+ +-----------------+ +---------------+  |
|                                                       [ Search flights ] |
|                                                                          |
+--------------------------------------------------------------------------+
| Demo project. Test data only. No real tickets or payments.               |
+--------------------------------------------------------------------------+
```

- **Airport field**: suggestions appear after 2 characters; each shows city, airport name and code. (F1-2)
- **Passengers**: a small panel with adults, children and infants steppers and "Done".
- **Return date** is hidden for one way.
- **Validation** on leaving a field: same origin and destination, return before departure, past dates, no infant without an adult. The message sits under the field.

| State | What the traveler sees |
| --- | --- |
| Empty | Form with today's date suggested; no airports filled |
| Loading | Airport suggestions show "Searching airports..." in the list |
| Populated | Form filled, "Search flights" enabled |
| Error | Field message ("Choose a different destination") or, if suggestions fail, "Airport suggestions unavailable. Type the 3-letter code." |
| Edge | No airport matches: "No airports match 'xyz'" |

Phone layout: fields stack in one column; the button is full width.

Accessibility: h1 "Find the best flight price..."; landmarks header, main, footer; keyboard entry point is the skip link, then "One way / Round trip".

---

## S2. Results

```
+--------------------------------------------------------------------------+
| [SkyRoute]                                  My bookings      [Sign in]   |
+--------------------------------------------------------------------------+
| BOG -> MAD  10 Mar - 24 Mar  1 adult  Economy             [Change search]|
+--------------------------------------------------------------------------+
| Providers: [ok Ignav] [ok SerpApi] [cached SkyRoute Air]                 |
+-----------------+--------------------------------------------------------+
| FILTERS         | 42 flights   Sort: [Best v]                             |
| Stops           | +----------------------------------------------------+ |
| [x] Nonstop     | | CHEAPEST                                            | |
| [x] 1 stop      | | Iberia  15:35 BOG -> 07:45+1 MAD  10h10  Nonstop    | |
| [ ] 2+ stops    | | Iberia  12:30 MAD -> 16:05 BOG    10h35  Nonstop    | |
| Airlines        | |                                   USD 1,250.00      | |
| [x] Iberia      | |                       [ Book on Ignav  (opens site) ] | |
| [x] Avianca     | | Available on 2 sites  v                             | |
| Departure time  | +----------------------------------------------------+ |
| [ morning v ]   | +----------------------------------------------------+ |
| Price           | | FASTEST  BEST                                       | |
| [====o----]     | | SkyRoute Air 09:00 BOG -> 23:40 MAD 9h40 Nonstop    | |
| Duration        | | ...                               USD 1,310.00      | |
| [====o----]     | |                                   [ Select seat ]   | |
| [Clear all]     | +----------------------------------------------------+ |
+-----------------+--------------------------------------------------------+
```

Expanded "Available on N sites" (inside the card):

```
| Available on 2 sites  ^                                                  |
|   Ignav          USD 1,250.00   [ Book on Ignav ]                        |
|   SerpApi        USD 1,279.00   [ Book on SerpApi ]                      |
```

- **Two kinds of action** (Q1): real-provider offers show "Book on <site>", which opens the provider's site in a new tab and says so; SkyRoute Air offers show "Select seat", which opens S3.
- **Tags** (F2-5): Cheapest, Fastest and Best are text labels, never color alone. "Best" is a trim candidate (scope document); without it, sorting offers Cheapest and Fastest only.
- **Status strip** (Q5, F2-9): one chip per provider, each with an icon and a word: "ok", "cached", "quota used up", "error", "slow (timed out)". Chips are not buttons.
- **Partial results** (protected, intent statement): when any provider failed, a line under the strip: "Some sites did not answer. Showing results from 2 of 3." The results still show.
- **Filters** (Q7, F2-7): stops, airlines, departure time, price, and duration. Secondary filters, duration included, are trim candidates (intent backlog). Filter changes apply at once; the count updates and is announced.
- **Change search** opens the compact form in place; the page address keeps the search so it can be shared and reloaded (Q3).

| State | What the traveler sees |
| --- | --- |
| Loading | Strip shows each provider as "searching..."; three skeleton cards; after 5 seconds: "Still waiting for some sites..." |
| Populated | Cards sorted by Best (or Cheapest if Best is trimmed) |
| Empty | "No flights found for these dates. Try nearby dates or a different airport." with [Change search] |
| Empty after filters | "No flights match your filters." with [Clear all] |
| Partial | Results plus the partial-results line; the failed provider's chip shows "error" or "quota used up" |
| Error (all failed) | "We could not reach any flight site right now. Try again in a minute." with [Try again] |
| Edge | Long airline names wrap; 3+ segment trips show "2 stops (MIA, LIS)"; very long lists load 20 cards at a time with "Show more" |

Phone layout: the strip scrolls sideways; filters move behind a "Filters (3)" button that opens a bottom sheet with "Show 42 flights"; cards take the full width.

Accessibility: h1 "Flights from Bogota to Madrid"; landmarks header, nav (filters, as complementary), main, footer; keyboard entry point is "Change search", then filters, then the first card; result count and partial-results line in a polite live region.

---

## S3. Offer details and seat map (SkyRoute Air)

```
+--------------------------------------------------------------------------+
| [SkyRoute]                                  My bookings      [Sign in]   |
+--------------------------------------------------------------------------+
| < Back to results                                                        |
| SkyRoute Air  BOG -> MAD  10 Mar  09:00 - 23:40  9h40  Nonstop            |
| Fare: Economy   Bag: 1 x 23 kg   Total: USD 1,310.00                     |
+--------------------------------------+-----------------------------------+
|  Outbound  [Return]                  | Your seat                         |
|       A  B  C     D  E  F            | Outbound: 14C   Return: --        |
|   12 [ ][ ][x]   [ ][ ][ ]           |                                   |
|   13 [ ][#][ ]   [ ][#][ ]           | Legend:                           |
|   14 [ ][ ][S]   [#][ ][ ]           | [ ] free  [#] taken  [S] yours    |
|   15 [#][#][ ]   [ ][ ][ ]           | [x] not available                 |
|                                      |                                   |
|                                      | [ Confirm seats ]                 |
|                                      | You will sign in, then we hold    |
|                                      | your seats for 10 minutes.        |
+--------------------------------------+-----------------------------------+
```

- Anyone can browse this screen (Q4). Pressing "Confirm seats" while signed out goes to sign-in; on return the chosen seats are still selected and the hold is requested at once.
- Seats use a letter-number label and a pattern or symbol per state, never color alone. One seat per passenger per flight.
- **Conflict** (phase 3 demo): if the seat was taken in the meantime: "Seat 14C was just taken by someone else. Choose another seat." The map refreshes with 14C taken and focus returns to the map.

| State | What the traveler sees |
| --- | --- |
| Loading | Skeleton seat grid |
| Populated | Seat grid with free, taken and selected seats |
| Empty | "This flight is sold out." with [Back to results] |
| Error | "We could not load the seat map. Try again." with [Try again] |
| Edge | Seat taken during sign-in or at confirm: the conflict message above; offer no longer available: "This fare is no longer available." with [Back to results] |

Phone layout: the seat summary moves below the map; the map scrolls vertically; seats keep a 44 px touch size.

Accessibility: h1 "Choose your seat"; landmarks header, main, footer; keyboard entry point is the outbound/return tabs; the seat grid is moved with arrow keys and each seat is announced as "Row 14, seat C, window, free".

---

## S4. Sign in / Sign up

Hosted by the sign-in provider, styled with the SkyRoute name. Fields: email and password; link "Create account" (name, email, password). After success the traveler returns to the screen they came from (S3 with seats kept, or My bookings).

| State | What the traveler sees |
| --- | --- |
| Error | "Email or password is incorrect." under the form |
| Edge | Cancelled sign-in returns to S3 with the seats still selected and nothing held |

Accessibility: h1 "Sign in to SkyRoute"; landmarks main; keyboard entry point is the email field.

---

## S5. Checkout (passenger details and payment)

```
+--------------------------------------------------------------------------+
| [SkyRoute]                                  My bookings     [Ana v]      |
+--------------------------------------------------------------------------+
| Seats held for  [ 09:41 ]  Seat 14C (out), 20A (return)                  |
+--------------------------------------+-----------------------------------+
| 1 Passenger                          | Summary                           |
|   First name  [__________]           | BOG -> MAD  10 Mar   14C          |
|   Last name   [__________]           | MAD -> BOG  24 Mar   20A          |
|   Date of birth [__/__/____]         | Fare        USD 1,250.00          |
|   Email       [__________]           | Seats       USD    60.00          |
| 2 Payment (simulated)                | Total       USD 1,310.00          |
|   Test card   [4242 4242 4242 4242]  |                                   |
|   Expiry [MM/YY]  CVC [___]          |                                   |
|   Use test cards only. Nothing is    |                                   |
|   charged.                           |                                   |
|                         [ Pay USD 1,310.00 ]                             |
+--------------------------------------+-----------------------------------+
```

- **Countdown** (F3-9): always visible; at 2 minutes left it shows "2 minutes left" in text and announces it once.
- **Only the fields a booking needs** (feasibility: data protection).
- **Pay** is disabled while a payment is in progress and shows "Paying..."; pressing it twice never pays twice.
- **Hold runs out** (Q8): the form locks, a message reads "Your 10 minutes ran out and the seats were released." with [Choose seats again], which returns to S3. Typed passenger details are kept for the next attempt.

| State | What the traveler sees |
| --- | --- |
| Populated | Form, countdown, summary |
| Loading | "Paying..." on the button, form read-only |
| Error (card declined) | "The test card was declined. Try another test card." Hold keeps running |
| Error (system) | "We could not finish the payment. You have not been charged. Try again." |
| Edge | Hold expired (above); returning with the browser back button after paying shows the confirmation, not a second payment |

Phone layout: the summary collapses into a "Total USD 1,310.00" bar above the Pay button; the countdown stays pinned at the top.

Accessibility: h1 "Checkout"; landmarks header, main, complementary (summary), footer; keyboard entry point is "First name"; fields grouped with legends "Passenger" and "Payment"; countdown announced at 2 minutes and on expiry only.

---

## S6. Confirmation

```
+--------------------------------------------------------------------------+
| Booking confirmed                                                        |
| Booking code (PNR):  K7Q2ZP                                              |
| BOG -> MAD 10 Mar 09:00  seat 14C   |   MAD -> BOG 24 Mar  seat 20A      |
| Passenger: Ana Ruiz      Paid: USD 1,310.00 (card ending 4242)           |
|                    [ Go to my bookings ]   [ New search ]                |
+--------------------------------------------------------------------------+
```

| State | What the traveler sees |
| --- | --- |
| Loading | "Confirming your booking..." |
| Populated | As above |
| Error | "Payment went through but confirmation is taking longer than usual. Check My bookings in a minute." |

Accessibility: h1 "Booking confirmed"; landmarks header, main, footer; keyboard entry point is the h1 (focus moves there on arrival).

---

## S7. My bookings

```
+--------------------------------------------------------------------------+
| My bookings                                                              |
| +----------------------------------------------------------------------+ |
| | K7Q2ZP  BOG -> MAD  10 Mar 2027   Confirmed        [Details] [Cancel] | |
| | P3M8LD  BOG -> MIA  02 Feb 2027   Cancelled        [Details]          | |
| | X1Y2Z3  BOG -> LIM  15 Jan 2027   Expired          [Details]          | |
| +----------------------------------------------------------------------+ |
+--------------------------------------------------------------------------+
```

- **Cancel** opens a confirmation dialog: "Cancel booking K7Q2ZP? Seats 14C and 20A will be released. This cannot be undone." [Keep booking] [Cancel booking]. Focus returns to the row afterwards and the new status is announced.
- Status is always a word, never color alone.
- A delete-my-data action is a trim candidate (intent backlog); if kept, it lives at the bottom of this page.

| State | What the traveler sees |
| --- | --- |
| Empty | "You have no bookings yet." with [Search flights] |
| Loading | Skeleton rows |
| Error | "We could not load your bookings. Try again." |
| Edge | Cancelling an already-cancelled booking: "This booking is already cancelled." |

Phone layout: each row becomes a card with the actions underneath.

Accessibility: h1 "My bookings"; landmarks header, main, footer; keyboard entry point is the first booking row.

---

## Phase Mapping

| Phase | Screens delivered |
| --- | --- |
| 0 | Shell only: header, footer, an empty Search page that calls the backend and shows the answer (walking skeleton) |
| 1 | S1 Search, S2 Results with one provider (no filters, no tags, no status strip yet) |
| 2 | S2 complete: tags, filters, sorting, "Available on N sites", status strip, partial results |
| 3 | S3 to S7 |

## Assumptions & Open Questions

None.
