# 05 - Flows

## Search (fan-out with partial results)

```mermaid
sequenceDiagram
  autonumber
  participant FE as Angular
  participant GW as api-gateway
  participant SS as search-service
  participant R as Redis
  participant P as Providers (4, in parallel)

  FE->>GW: POST /api/v1/searches
  GW->>SS: forward with X-Correlation-Id (lowercase UUID)
  par for each active provider
    SS->>R: cached result? (not for SkyRoute Air)
    alt cache hit
      R-->>SS: offers
    else circuit open
      SS-->>SS: mark as CIRCUIT_OPEN
    else quota exhausted
      SS->>R: reserve one call (refused)
      SS-->>SS: mark as SKIPPED_QUOTA
    else call allowed
      SS->>R: reserve one call (checks every limit and counts it in one step)
      SS->>P: POST /internal/v1/offers/search (budget 12.3 s for Ignav, 4 s for the others)
      opt failed within 2 s with no connection, a lost connection or a 5xx
        SS->>R: settle, then reserve again after 200 ms
        SS->>P: the same search once more, in the time that is left
      end
      P-->>SS: offers (common model), real or WireMock
      SS->>R: store with TTL; settle the reservation
    end
  end
  SS->>SS: convert currency, normalize, de-duplicate by fingerprint, rank best first, tag
  SS-->>GW: COMPLETE or PARTIAL result (503 when no provider answered)
  GW-->>FE: 200 OK
```

Text fallback: the gateway forwards the search with the correlation ID; `search-service` asks every active provider at the same time, each from the cache when it can, otherwise with a call reserved against its quota first and settled afterwards, so that only a real call that was sent stays counted; a call that failed fast is made once more with a reservation of its own; providers that were skipped or have an open circuit are marked; the results are converted, merged, ranked and tagged, and returned as `COMPLETE` or `PARTIAL`.

Notes:

- Parallel calls use Java virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`) or `CompletableFuture`. The whole search ends within 13.1 s; Ignav has a budget of 12.3 s and the others 4 s. A provider's single retry happens inside its budget, 200 ms after a failure within the first 2 s: no connection, a connection lost before the whole answer arrived, or HTTP 5xx. It is never made when a connected provider does not answer in time. After a lost connection or a 5xx the first call may have been real, so both calls may count against the allowance.
- Each provider has its own circuit. It opens when half of the last 10 calls failed; for 30 s the provider is not called and shows `CIRCUIT_OPEN`. Then one call tries it, and the circuit closes when that call works. A retry is made only while the circuit is closed.
- When at least one provider answers, its offers are returned even if others failed. When none answers, the answer is `503 /problems/no-provider-available`; when all were skipped for quota it is `200` `PARTIAL` with no offers.
- Settling keeps every real call that was sent, also after a timeout, and gives back a simulated one and one that never reached the provider (see [Caching and quota strategy](03-providers.md#caching-and-quota-strategy)). Settling and storing run at the same time and take at most 200 ms.
- When Redis cannot be reached, the providers with a limit are not called and show `ERROR`. SkyRoute Air has none, so the search answers `200` `PARTIAL` with its offers, and `503 /problems/no-provider-available` only when it fails too.
- Offer details come from the stored search. SkyRoute Air is never stored, so `GET /api/v1/offers/{offerId}` asks it for the offer as it is now, without a retry, and answers `410` when it is no longer sold.
- Until `provider-serpapi` and `skyroute-air` exist, stand-ins of the local stack answer in their place.
- Phase 4 (optional): stream results progressively with Server-Sent Events, so the frontend renders each provider as it responds.

## Booking link on request

For an offer of a provider that gives its links apart from the search (Ignav). Each lookup uses the provider's allowance, so it happens only when the traveler presses "Book on...", and once for each offer.

```mermaid
sequenceDiagram
  autonumber
  participant FE as Angular
  participant GW as api-gateway
  participant SS as search-service
  participant R as Redis
  participant P as Provider adapter

  FE->>GW: POST /api/v1/offers/{offerId}/booking-link
  GW->>SS: forward
  SS->>R: read the stored search and the link
  alt link already known
    R-->>SS: link
  else this request takes the claim
    SS->>R: take the claim, then reserve one call
    SS->>P: POST /internal/v1/offers/booking-link (6.3 s budget)
    P-->>SS: link, no suitable link, or offer unknown
    SS->>R: settle the reservation; store the link and end the claim
  else another request holds the claim
    SS->>R: look every 100 ms until the link or the end of the claim is there
  end
  SS-->>GW: available, with the link, or not
  GW-->>FE: 200 OK
```

Text fallback: `search-service` reads the stored search and the link together. A known link is the answer. Otherwise one request takes the claim of the offer in one step in Redis, reserves a call, asks the adapter, settles, and stores the link; every other request waits for it and gives the same answer without a call.

- The link is kept until its search expires. A claim whose holder dies disappears by itself, 6 s after it was taken.
- When the quota is used up the answer is `503 /problems/provider-paused`; when the lookup fails, `503 /problems/no-provider-available`, and pressing again after 5 s makes a new lookup.
- When the provider no longer knows the offer the answer is `410 /problems/offer-unavailable`, and the stored search is deleted so that the next one gets current offers.

## Booking on SkyRoute Air (orchestrated saga)

The MVP flow (phase 3). `booking-service` calls `payment-service` directly and decides from its answer; payment events and email notifications start in phase 4.

```mermaid
sequenceDiagram
  autonumber
  participant FE as Angular
  participant BS as booking-service
  participant SA as skyroute-air
  participant PS as payment-service
  participant BUS as SNS topic

  FE->>BS: POST /bookings (Idempotency-Key)
  BS->>BS: create booking (CREATED)
  BS->>SA: POST /internal/v1/holds (every seat, key = booking ID)
  alt all seats available
    SA-->>BS: holdId, total in USD
    BS->>BS: SEAT_HELD, convert total, outbox booking.seat-held
    BS-->>FE: 201 SEAT_HELD (priceChanged when the fare moved)
  else any seat taken
    SA-->>BS: 409 with the seats
    BS->>BS: FAILED
    BS-->>FE: 409 seat-unavailable
  end

  FE->>BS: POST /bookings/{id}/payment (Idempotency-Key)
  BS->>BS: PAYMENT_PENDING
  BS->>PS: POST /internal/v1/payments (3 s, 1 retry with the same key)
  alt payment approved
    PS-->>BS: approved
    BS->>SA: POST /holds/{holdId}/confirm (up to 2 retries)
    alt ticketed
      SA-->>BS: PNR
      BS->>BS: CONFIRMED, outbox booking.confirmed
    else ticketing failed
      BS->>PS: refund
      BS->>SA: DELETE /holds/{holdId} (compensation)
      BS->>BS: FAILED (TICKETING_FAILED)
    end
  else declined, fewer than 3 times
    PS-->>BS: declined
    BS->>BS: back to SEAT_HELD, hold still running, no event
  else declined the third time
    PS-->>BS: declined
    BS->>SA: DELETE /holds/{holdId} (compensation)
    BS->>BS: CANCELLED (PAYMENT_FAILED), outbox booking.cancelled
  else timeout
    BS->>BS: stays PAYMENT_PENDING; retry with the same key
  end
  BS-->>BUS: outbox publisher sends the events
```

Text fallback: the booking is created and all its seats are held together, or it fails with a conflict. Paying moves it to `PAYMENT_PENDING`. An approved payment is ticketed (with up to two retries) and confirmed, or refunded and failed when ticketing keeps failing. A declined payment returns the booking to `SEAT_HELD` until the third decline, which cancels it and releases the seats. A timeout keeps it pending, and a retry with the same key never charges twice.

Ticketing retries wait 1 s and then 2 s, each call with a 2 s timeout (about 9 s in the worst case), and stop when the seat hold runs out; a lapsed hold counts as a ticketing failure. When the price changed at hold time, the traveler confirms it (`POST /bookings/{id}/price-confirmation`) before paying. Cancelling while a payment is in progress answers `409 /problems/payment-in-progress`.

## Booking states

```mermaid
stateDiagram-v2
  [*] --> CREATED
  CREATED --> SEAT_HELD: seats held
  CREATED --> FAILED: seats unavailable or provider error
  SEAT_HELD --> PAYMENT_PENDING: payment started
  SEAT_HELD --> EXPIRED: 10 min without payment
  SEAT_HELD --> CANCELLED: cancelled by user
  PAYMENT_PENDING --> CONFIRMED: payment approved and ticketed
  PAYMENT_PENDING --> SEAT_HELD: payment declined (fewer than 3 declines)
  PAYMENT_PENDING --> CANCELLED: third decline (PAYMENT_FAILED)
  PAYMENT_PENDING --> FAILED: ticketing failed (payment refunded)
  PAYMENT_PENDING --> EXPIRED: no approval within the 30 s grace
  CONFIRMED --> CANCELLED: cancelled by user (seats released, payment refunded)
  CONFIRMED --> [*]
  CANCELLED --> [*]
  EXPIRED --> [*]
  FAILED --> [*]
```

Text fallback: `CREATED` becomes `SEAT_HELD` or `FAILED`; `SEAT_HELD` becomes `PAYMENT_PENDING`, `EXPIRED` or `CANCELLED`; `PAYMENT_PENDING` becomes `CONFIRMED`, returns to `SEAT_HELD` after a decline, or ends `CANCELLED` (third decline), `FAILED` (ticketing failed) or `EXPIRED` (grace passed); a `CONFIRMED` booking can be cancelled. The saga releases the seats whenever a booking ends without confirmation, and no step is applied twice when retried.

## Seat concurrency

Problem: two users select seat 14A on the same flight at the same time.

Solution in `skyroute-air`:

1. Table `seat_inventory (flight_id, seat_number, status, hold_id, held_until, version)` with a unique key on `(flight_id, seat_number)`.
2. Each seat is taken with a single conditional update: `UPDATE ... SET status='HELD', hold_id=?, held_until=now()+10min30s WHERE flight_id=? AND seat_number=? AND (status='AVAILABLE' OR (status='HELD' AND held_until < now()))`.
3. If 0 rows are updated, the seat is not available. All seats of one booking (every seated passenger on every flight) are held in one database transaction: if any seat fails, none is held and the service returns `409` naming the unavailable seats. The database guarantees that only one update wins each seat.
4. Expiry is split between two services ([ADR 0008](adr/0008-hold-expiry-split.md)). The booking's hold lasts 10 minutes and `booking-service` runs the expiry job: a booking with no payment in progress becomes `EXPIRED` at 10 minutes and its seats are released at once; a booking in `PAYMENT_PENDING` gets up to 30 s more. In `skyroute-air` each seat stays held until `held_until` (10 min 30 s), so nobody can take a seat while its payment finishes, and a seat whose `held_until` has passed can be held again even if no job has run. Both services use server UTC time, and `skyroute-air` is the authority on seat state.
5. Mandatory test: a Testcontainers integration test that runs 50 threads against the same seat and asserts that exactly one succeeds.

## Idempotency

- `POST /bookings` and `POST /bookings/{id}/payment` require an `Idempotency-Key` header; a missing key answers `400`.
- The service stores `(key, request hash, response)` for 24 hours: the same key returns the same response; the same key with a different body returns `422`.
- Each service keeps its own idempotency records in its own database: `booking-service` for bookings, `payment-service` for payments. Calls from `booking-service` to `skyroute-air` use the booking ID as the key.
- This makes retries safe from the frontend and between services. The Pay button is disabled while a payment runs, and pressing it twice or reloading never pays twice.

## Reliable event publishing (transactional outbox)

1. In the same transaction that changes the booking state to `SEAT_HELD`, `CONFIRMED`, `CANCELLED` or `EXPIRED`, the event is inserted into an `outbox` table in the `booking` database.
2. A publisher reads the `outbox` table every second, publishes to the SNS topic `skyroute-booking-events` and marks the event as sent, within 5 seconds of the change; a failed publish is retried and never lost.
3. A confirmed booking can never exist without its event, and no event is published for a booking that was not saved.
4. Events carry no passenger names, emails or birth dates.

## Simulated payments

| Test card | Result |
| --- | --- |
| `4242 4242 4242 4242` | Approved |
| `4000 0000 0000 0002` | Declined (insufficient funds) |
| `4000 0000 0000 9995` | Timeout (retry testing) |
| Any other number | Declined ("not a test card") |

- A declined payment returns the booking to `SEAT_HELD` with the hold still running and the message "The test card was declined. Try another test card."; the third decline cancels the booking and releases the seats.
- A timeout does not count as a decline; retrying with the same `Idempotency-Key` never charges twice.
- Cancelling a confirmed booking marks its simulated payment as refunded ("Cancelled, refunded (simulated)").
- `payment-service` never stores full card numbers: only the last four digits and the card brand. The full number and the CVC never reach logs, traces or storage.
