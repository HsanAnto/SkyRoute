# User Flows - SkyRoute MVP

Upstream inputs: `ideation/intent-capture/intent-statement.md` (intent statement: anonymous and registered traveler), `ideation/scope-definition/scope-document.md` (scope document), `ideation/scope-definition/intent-backlog.md` (intent backlog). Screens S1 to S7 are drawn in `wireframes.md`.

## Core Flow

```mermaid
flowchart TD
  S1["S1 Search"] -->|Search flights| S2["S2 Results"]
  S2 -->|Book on site| EXT(["Provider site, new tab"])
  S2 -->|Select seat, SkyRoute Air| S3["S3 Seat map"]
  S3 -->|Confirm seats, signed out| S4["S4 Sign in or sign up"]
  S4 -->|Success, seats kept| HOLD{"Seats still free?"}
  S3 -->|Confirm seats, signed in| HOLD
  HOLD -->|Yes, 10-minute hold| S5["S5 Checkout"]
  HOLD -->|No| S3
  S5 -->|Pay| PAY{"Payment"}
  PAY -->|Approved| S6["S6 Confirmation"]
  PAY -->|Declined| S5
  S5 -->|Hold ran out| S3
  S6 --> S7["S7 My bookings"]
  S7 -->|Cancel and confirm| S7
```

Text fallback: Search leads to Results. From Results, a real-provider offer opens the provider's site; a SkyRoute Air offer opens the seat map. Confirming seats asks for sign-in if needed, then holds the seats for 10 minutes if they are still free, or returns to the seat map if not. Checkout pays; approval leads to Confirmation and then My bookings; a declined card stays on Checkout; an expired hold returns to the seat map. My bookings allows cancellation.

## F1. Compare prices and buy on a provider's site

Persona: anonymous traveler. Trigger: wants the best price for a trip.

1. S1 Search -> enters BOG, MAD, dates, passengers, cabin, presses "Search flights" -> S2 opens with the search in its address.
2. S2 Results -> reads the status strip and the tags, filters and sorts -> the list updates.
3. S2 Results -> expands "Available on 2 sites" -> sees each site's price.
4. S2 Results -> presses "Book on Ignav" -> the provider's page opens in a new tab.

Success outcome: the traveler is on the provider's site for that flight.

Error paths:
- One provider fails -> partial-results line, failed chip shows "error" -> the traveler keeps comparing the others (phase 2 demo).
- All providers fail -> "We could not reach any flight site right now." -> [Try again].
- No flights -> empty message -> [Change search].

## F2. Book a seat on SkyRoute Air

Persona: registered traveler (or anonymous traveler who signs up on the way). Trigger: chooses a SkyRoute Air offer.

1. S2 Results -> presses "Select seat" -> S3 shows the seat map.
2. S3 -> picks 14C outbound and 20A return -> seats show as "yours".
3. S3 -> presses "Confirm seats" -> if signed out, S4 sign-in; on return the seats are still selected.
4. System holds the seats for 10 minutes -> S5 with the countdown.
5. S5 -> fills passenger details and a test card, presses "Pay" -> "Paying...".
6. System confirms -> S6 shows the booking code.

Success outcome: S6 Confirmation with the booking code; the booking appears in My bookings as Confirmed.

Error paths:
- Seat taken by someone else at confirm -> "Seat 14C was just taken..." -> the traveler picks another seat (phase 3 demo).
- Sign-in cancelled -> back on S3, seats selected, nothing held.
- Card declined -> message on S5, hold keeps running -> another test card.
- Hold runs out -> form locks, "the seats were released" -> [Choose seats again] back to S3, passenger details kept.
- "Pay" pressed twice, or the page reloaded during payment -> only one payment; the traveler lands on S6.

## F3. Manage bookings

Persona: registered traveler. Trigger: wants to see or cancel a booking.

1. Header -> "My bookings" -> signs in if needed -> S7 lists bookings with status words.
2. S7 -> presses "Cancel" on a confirmed booking -> confirmation dialog.
3. Dialog -> "Cancel booking" -> the row shows "Cancelled" and the change is announced.

Success outcome: the booking shows as Cancelled and its seats are free again.

Error paths:
- List fails to load -> "We could not load your bookings." -> [Try again].
- Booking already cancelled -> "This booking is already cancelled."

## Assumptions & Open Questions

None.
