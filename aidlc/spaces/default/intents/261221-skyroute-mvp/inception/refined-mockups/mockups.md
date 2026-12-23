# Refined Mockups - SkyRoute MVP (mid fidelity)

Upstream inputs: `ideation/rough-mockups/wireframes.md` (screens S1 to S7, states, phone layouts), `ideation/rough-mockups/user-flow.md` (flows F1 to F3), `inception/user-stories/stories.md` (US1.1 to US4.14, defaults D1 to D8), `inception/requirements-analysis/requirements.md` (FR and NFR IDs), `inception/practices-discovery/team-practices.md` (Angular Material, axe, Playwright per phase). Answers: `refined-mockups-questions.md` Q1 to Q6.

Companion documents: `interaction-spec.md` (components and behavior), `design-system-mapping.md` (theme, tokens, Material components), `accessibility-checklist.md`.

## Global decisions

| Topic | Decision | Source |
| --- | --- | --- |
| Theme | Material 3, SkyRoute theme, light and dark following the system setting | Q1 |
| Layouts | Phone < 600 px, tablet 600 to 1023 px, desktop >= 1024 px | Q2 |
| Seat hold | Essential time limit, no extension; countdown always visible | Q3, FR10.4, FR14.2 |
| Several passengers | Passenger list beside the seat map, auto-advance; infants on an adult's lap | Q4, FR3.7, FR10.3 |
| Date of birth | Three fields: day, month, year | Q5, FR14.1, D3 |
| Formats | "10 Mar 2027", 24-hour local airport time, "+1"; "USD 1,250.00" | Q6, FR6.1, FR3.6 |
| Results arrival | One answer per search within 13.5 s (corrected 2026-12-22); no streaming in this intent, unless U7 decides its open question otherwise | D1, requirements section 6 |
| Language | English only | team practices |

Shell on every screen (US1.3, FR1.4): header with the SkyRoute logo (link to Search), "My bookings", and "Sign in" or the user menu; skip link "Skip to main content" first; footer "Demo project. Test data only. No real tickets or payments."

---

## S0. Shell and walking skeleton (phase 0)

```
+--------------------------------------------------------------------------+
| [Skip to main content]                                                   |
| SkyRoute                                  My bookings        [Sign in]   |
+--------------------------------------------------------------------------+
|  Skeleton check                                                          |
|  [ Search flights ]                                                      |
|  2 stub offers received.  Correlation ID: 7f3c...e21                     |
|  - STUB  BOG -> MAD  USD 1,000.00                                        |
+--------------------------------------------------------------------------+
| Demo project. Test data only. No real tickets or payments.               |
+--------------------------------------------------------------------------+
```

- Shows the correlation ID of the last call so the owner can find the trace in Jaeger (US1.3, AC1.3.2).
- Error: "The search service did not answer. Correlation ID: ..." (AC1.3.4).
- Replaced by S1 in phase 1.

---

## S1. Search (phase 1)

Desktop (>= 1024 px):

```
+--------------------------------------------------------------------------+
| SkyRoute                                  My bookings        [Sign in]   |
+--------------------------------------------------------------------------+
|  Find the best flight price across airlines and travel sites   (h1)      |
|                                                                          |
|  ( ) One way   (o) Round trip                                            |
|  [ From: Bogota (BOG)      ] [<->] [ To: Madrid (MAD)        ]           |
|  [ Depart 10 Mar 2027 ] [ Return 24 Mar 2027 ]                           |
|  [ 1 adult            v ] [ Economy v ] [ USD v ]                        |
|                                               [ Search flights ]         |
+--------------------------------------------------------------------------+
```

- Currency select (USD, EUR, COP) added to the form (US2.5, FR3.6); default USD.
- Airport autocomplete: after 2 characters, up to 10 options "Bogota - El Dorado (BOG), Colombia" (US2.1).
- Passenger panel (menu anchored to the field):

```
+-------------------------------------+
| Adults (12+)          [-]  1  [+]   |
| Children (2-11)       [-]  0  [+]   |
| Infants (under 2,     [-]  0  [+]   |
|   on an adult's lap)                |
| Up to 9 passengers.        [Done]   |
+-------------------------------------+
```

- The minus and plus buttons disable at the limits (at least 1 adult, at most 9 in total, infants no more than adults), so most errors cannot be made (FR3.7, AC2.2.3). The rule that blocks a press is shown as text under the steppers, for example "Each infant needs an adult."
- Field errors appear on leaving the field and again on submit; on submit, focus moves to the first field in error (AC2.2.2).

Tablet and phone: one column; swap button between From and To stays; the button is full width on phone.

---

## S2. Results (phase 1 basic, phase 2 complete)

Desktop:

```
+--------------------------------------------------------------------------+
| BOG -> MAD  10 Mar - 24 Mar  1 adult  Economy  USD      [Change search]  |
+--------------------------------------------------------------------------+
| Sites: (ok) Ignav   (cached) SerpApi   (error) SkyRoute Air              |
| Some sites did not answer. Showing results from 2 of 3.                  |
+-------------------+------------------------------------------------------+
| Filters           | 42 flights          Sort by [ Best v ]               |
| Stops             | +--------------------------------------------------+ |
| [x] Nonstop (12)  | | [CHEAPEST]                                       | |
| [x] 1 stop (25)   | | Iberia     15:35 BOG -> 07:45 +1 MAD             | |
| [ ] 2+ stops (5)  | |            10h 10m  Nonstop                      | |
| Airlines          | | Iberia     12:30 MAD -> 16:05 BOG                | |
| [x] Iberia        | |            10h 35m  Nonstop                      | |
| [x] Avianca       | |                              USD 1,250.00        | |
| Departure         | |                              total, 1 traveler   | |
| [x] Morning 05-12 | |               [ Book on Ignav (opens new tab) ]  | |
| [ ] Afternoon     | | Available on 2 sites                         [v] | |
| Max price         | +--------------------------------------------------+ |
| [====o-----] 1400 | +--------------------------------------------------+ |
| Max duration      | | [FASTEST] [BEST]                                 | |
| [======o---] 14h  | | SkyRoute Air 09:00 BOG -> 23:40 MAD  9h 40m ...  | |
| [Clear all]       | |                              USD 1,310.00 approx.| |
|                   | |                              [ Select seat ]     | |
|                   | +--------------------------------------------------+ |
|                   |               [ Show more (20 of 42 shown) ]         |
+-------------------+------------------------------------------------------+
```

- Provider status chips: icon plus word; read-only (US3.9, FR6.6). Words: "ok", "cached", "quota used up", "error", "timed out"; a provider skipped by its lifetime, monthly or daily limit shows "quota used up".
- Price block: amount, then "total, N travelers"; "approx." when converted (US2.5, AC2.5.2).
- Tags are text chips: "Cheapest", "Fastest", "Best" (US3.4, US3.5).
- Filter options show counts in brackets; counts and "42 flights" update at once and are announced (US3.6).
- Phase 1 shows only the header line, the list, "Book on Ignav" and "Show more" (wireframes phase mapping).

Loading (D8):

```
| Sites: (searching...) Ignav   (searching...) SerpApi   (searching...) SkyRoute Air |
| [ skeleton card ] [ skeleton card ] [ skeleton card ]                    |
| Still waiting for some sites...        <- shown after 2 s               |
```

States: empty, empty after filters, partial, all failed and all paused for quota use the messages in `interaction-spec.md` section "Messages" (FR6.8, D4).

Tablet: filters move to a side drawer opened by "Filters (3)"; the list takes the full width.
Phone: chips scroll sideways; "Filters (3)" opens a bottom sheet with "Show 42 flights"; each card stacks the price and button under the slices.

---

## S3. Offer details and seat map (phase 3)

Desktop, round trip, 2 adults and 1 infant:

```
+--------------------------------------------------------------------------+
| < Back to results                                                        |
| Choose your seats (h1)                                                   |
| SkyRoute Air  BOG -> MAD  10 Mar 09:00 - 23:40  9h 40m  Nonstop          |
| Economy  1 x 23 kg bag   Fare USD 2,620.00 for 3 travelers               |
+----------------------------------------+---------------------------------+
| [ Outbound 10 Mar ]  [ Return 24 Mar ] | Travelers - Outbound            |
|                                        | > Adult 1        14C  +USD 20   |
|       A  B  C     D  E  F              |   Adult 2        (choose seat)  |
|   12 [ ][ ][X]   [ ][ ][ ]   exit      |   Infant 1  on the lap of       |
|   13 [ ][#][ ]   [ ][#][ ]             |             Adult 1             |
|   14 [ ][ ][1]   [#][ ][ ]             |                                 |
|   15 [#][#][ ]   [ ][ ][ ]             | Legend                          |
|                                        | [ ] free   [#] taken            |
|                                        | [1] your traveler 1             |
|                                        | [X] not available               |
|                                        | Window +USD 20  Aisle +USD 15   |
|                                        | Exit row +USD 40  Middle free   |
|                                        |                                 |
|                                        | Seats  USD 20.00                |
|                                        | Total  USD 2,640.00             |
|                                        | [ Confirm seats ]               |
|                                        | You will sign in, then we keep  |
|                                        | your seats for 10 minutes.      |
+----------------------------------------+---------------------------------+
```

- Passenger list (Q4): the active traveler is marked ">" and in bold; picking a free seat assigns it to the active traveler and makes the next traveler without a seat active; when all have seats on this flight, focus moves to the next flight's tab, then to "Confirm seats". Selecting a traveler in the list makes them active to change their seat.
- Infants have no seat; each is paired with a different adult, editable with a "Change adult" select under the infant (FR3.7).
- Seats show the traveler's number inside the seat ("1", "2") plus a pattern; states differ by symbol and pattern, never by color alone (NFR14).
- Surcharges are in the legend and in the seat's accessible name; the running total includes them (FR8.2).
- "Confirm seats" is disabled until every seated traveler has a seat on every flight; the hint names the missing ones: "Choose a seat for Adult 2 on the return flight."
- Price changed at hold time (D6): dialog "The price changed from USD 2,640.00 to USD 2,700.00." with [Continue at USD 2,700.00] [Back to results].
- Conflict: "Seat 14C was just taken by someone else. Choose another seat." The map refreshes and focus returns to that traveler in the list.

Tablet: summary panel below the map, travelers list above it. Phone: the travelers list is a horizontal row of chips above the map; the total and "Confirm seats" are a bar fixed to the bottom; seats keep a 44 px touch target and the map scrolls vertically.

---

## S4. Sign in and sign up (phase 3)

Hosted by Keycloak with a SkyRoute login theme (light and dark CSS following the system setting): logo, h1 "Sign in to SkyRoute", email, password, [Sign in], link "Create account". Sign-up: first name, last name, email, password with the hint "At least 8 characters." The realm sets the 8-character minimum (US4.1). Cancelling returns to S3 with seats still selected and nothing held (wireframes S4).

---

## S5. Checkout (phase 3)

Desktop:

```
+--------------------------------------------------------------------------+
| Seats kept for 09:41   Outbound 14C, 14D   Return 20A, 20B   (sticky)    |
+----------------------------------------+---------------------------------+
| Checkout (h1)                          | Summary                         |
| Travelers                              | BOG -> MAD 10 Mar  14C 14D      |
|  Adult 1                               | MAD -> BOG 24 Mar  20A 20B      |
|   First name [________]                | 2 adults, 1 infant              |
|   Last name  [________]                | Fare      USD 2,620.00          |
|   Date of birth                        | Seats     USD    80.00          |
|   For example 27 3 1990                | Total     USD 2,700.00          |
|   Day [__] Month [__] Year [____]      |                                 |
|  Adult 2  ...                          |                                 |
|  Infant 1 (on the lap of Adult 1) ...  |                                 |
| Contact                                |                                 |
|   Email [______________]               |                                 |
|   We send nothing; used only for this  |                                 |
|   booking.                             |                                 |
| Payment (simulated)                    |                                 |
|   Card number [4242 4242 4242 4242]    |                                 |
|   Expiry [MM/YY]  CVC [___]            |                                 |
|   Use test cards only. Nothing is      |                                 |
|   charged.                             |                                 |
|                [ Pay USD 2,700.00 ]    |                                 |
+----------------------------------------+---------------------------------+
```

- One contact email per booking, not per passenger (FR14.1; the rough wireframe placed it per passenger).
- Date of birth: three numeric fields (Q5); age is checked against the date of the last flight (D3) with the messages in `interaction-spec.md`.
- Countdown: "Seats kept for mm:ss", sticky at the top on every size (FR14.2).
- Payment states (US4.5 to US4.7):

| State | What the traveler sees |
| --- | --- |
| Paying | Button "Paying..." with a progress spinner, form read-only |
| Declined, attempts left | "The test card was declined. Try another test card. 2 tries left." Card fields cleared and focused |
| Third decline | Page changes to "Booking cancelled: the payment was declined 3 times. Your seats were released." with [Search again] |
| Payment timed out | "We are still waiting for the payment answer. You have not been charged twice." with [Try again] (same key) |
| Not a test card | "This is not a test card." under the card number |
| Hold ran out | Form locks: "Your 10 minutes ran out and the seats were released." with [Choose seats again]; typed traveler data kept |

Tablet: summary below the form. Phone: the summary collapses into a "Total USD 2,700.00" bar above the Pay button; the countdown stays pinned at the top.

---

## S6. Confirmation (phase 3)

```
+--------------------------------------------------------------------------+
| Booking confirmed (h1, focused on arrival)                               |
| Booking code  K7Q2ZP                                                     |
| Outbound  BOG -> MAD  10 Mar 2027 09:00  Seats 14C, 14D                  |
| Return    MAD -> BOG  24 Mar 2027 16:05  Seats 20A, 20B                  |
| Travelers Ana Ruiz, Luis Ruiz, Sofia Ruiz (infant)                       |
| Paid      USD 2,700.00, card ending 4242 (simulated)                     |
|                    [ Go to my bookings ]   [ New search ]                |
+--------------------------------------------------------------------------+
```

Loading "Confirming your booking..."; after 5 s the message of AC4.9.3. The booking code is shown in a monospace font with letter spacing.

---

## S7. My bookings (phase 3)

```
+--------------------------------------------------------------------------+
| My bookings (h1)                                                         |
| Code    Route       Date          Status                                 |
| K7Q2ZP  BOG -> MAD  10 Mar 2027   Confirmed        [Details] [Cancel]    |
| --      BOG -> LIM  15 Jan 2027   Paying...        [Details] (Cancel     |
|                                                     not available while  |
|                                                     paying)              |
| P3M8LD  BOG -> MIA  02 Feb 2027   Cancelled, refunded (simulated)        |
| --      BOG -> CTG  05 Jan 2027   Expired          [Details]             |
+--------------------------------------------------------------------------+
| Delete my data (Could, US4.12)                                           |
+--------------------------------------------------------------------------+
```

- A table on desktop and tablet, a card per booking on phone (actions underneath).
- Status is a word and an icon. Cancel is hidden for cancelled and expired bookings and disabled with a reason while paying (AC4.7.3).
- Cancel dialog: "Cancel booking K7Q2ZP? Seats 14C, 14D, 20A and 20B will be released. This cannot be undone." [Keep booking] [Cancel booking]. Focus starts on [Keep booking].

---

## Screen-to-story map

| Screen | Stories |
| --- | --- |
| S0 | US1.3 |
| S1 | US2.1, US2.2, US2.5 |
| S2 | US2.3, US2.4, US2.6 (quota chips), US2.7 (cached chips), US3.2 to US3.9 |
| S3 | US4.2, US4.3 |
| S4 | US4.1, US4.13 |
| S5 | US4.4 to US4.8 |
| S6 | US4.9 |
| S7 | US4.10 to US4.12 |

Owner-only stories with no screen of their own: US1.1, US1.2, US1.4, US3.10, US3.11, US4.14 (shown through the chips and S0's correlation ID).

## Assumptions & Open Questions

- A provider skipped by the daily cap shows "quota used up", like the other quota cases, which keeps the five words of FR6.6.
- The Keycloak login theme is a CSS theme only; its error wording stays Keycloak's (story review R-06, accepted as risk).
