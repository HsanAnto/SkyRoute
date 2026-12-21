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
  GW->>SS: forward with X-Correlation-Id
  par for each active provider
    SS->>R: cached result?
    alt cache hit
      R-->>SS: offers
    else cache miss and quota available
      SS->>P: POST /internal/v1/offers/search (3 s timeout)
      P-->>SS: offers (common model)
      SS->>R: store with TTL and increment quota
    else circuit open or quota exhausted
      SS-->>SS: mark as SKIPPED
    end
  end
  SS->>SS: normalize, de-duplicate by fingerprint, rank, tag
  SS-->>GW: COMPLETE or PARTIAL result
  GW-->>FE: 200 OK
```

Notes:

- Parallel calls use Java virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`) or `CompletableFuture`; total latency is bounded by the slowest provider within its timeout.
- Phase 4 (optional): stream results progressively with Server-Sent Events, so the frontend renders each provider as it responds.

## Booking on SkyRoute Air (orchestrated saga)

```mermaid
sequenceDiagram
  autonumber
  participant FE as Angular
  participant BS as booking-service
  participant SA as skyroute-air
  participant PS as payment-service
  participant BUS as SNS/SQS
  participant NS as notification-service

  FE->>BS: POST /bookings (Idempotency-Key)
  BS->>BS: create booking (CREATED)
  BS->>SA: POST /internal/v1/holds (seat 14A)
  alt seat available
    SA-->>BS: holdId, expires in 10 min
    BS->>BS: SEAT_HELD
    BS-->>FE: 201 SEAT_HELD
  else seat taken
    SA-->>BS: 409
    BS->>BS: FAILED
    BS-->>FE: 409 seat-unavailable
  end

  FE->>BS: POST /bookings/{id}/payment (Idempotency-Key)
  BS->>PS: charge (simulated)
  alt payment approved
    PS-->>BUS: payment.succeeded
    BS->>SA: POST /holds/{holdId}/confirm
    SA-->>BS: PNR
    BS->>BS: CONFIRMED
    BS-->>BUS: booking.confirmed (outbox)
    BUS-->>NS: send confirmation email
  else payment declined
    PS-->>BUS: payment.failed
    BS->>SA: DELETE /holds/{holdId} (compensation)
    BS->>BS: CANCELLED (reason: PAYMENT_FAILED)
    BS-->>BUS: booking.cancelled
  end
```

## Booking states

```mermaid
stateDiagram-v2
  [*] --> CREATED
  CREATED --> SEAT_HELD: seat held
  CREATED --> FAILED: seat unavailable or provider error
  SEAT_HELD --> PAYMENT_PENDING: payment started
  SEAT_HELD --> EXPIRED: 10 min without payment
  SEAT_HELD --> CANCELLED: cancelled by user
  PAYMENT_PENDING --> CONFIRMED: payment approved and ticketed
  PAYMENT_PENDING --> CANCELLED: payment declined (seat released)
  CONFIRMED --> CANCELLED: cancelled by user (seat released)
  CONFIRMED --> [*]
  CANCELLED --> [*]
  EXPIRED --> [*]
  FAILED --> [*]
```

## Seat concurrency

Problem: two users select seat 14A on the same flight at the same time.

Solution in `skyroute-air`:

1. Table `seat_inventory (flight_id, seat_number, status, hold_id, hold_expires_at, version)` with a unique key on `(flight_id, seat_number)`.
2. A hold is a single conditional update: `UPDATE ... SET status='HELD', hold_id=?, hold_expires_at=now()+10min WHERE flight_id=? AND seat_number=? AND (status='AVAILABLE' OR (status='HELD' AND hold_expires_at < now()))`.
3. If 0 rows are updated, the seat is not available and the service returns `409`. The database guarantees that only one update wins.
4. A scheduled job releases expired holds, and `booking-service` marks the related bookings as `EXPIRED`.
5. Mandatory test: a Testcontainers integration test that runs 50 threads against the same seat and asserts that exactly one succeeds.

## Idempotency

- `POST /bookings` and `POST /bookings/{id}/payment` require an `Idempotency-Key` header.
- The service stores `(key, request hash, response)` for 24 hours: the same key returns the same response; the same key with a different body returns `422`.
- This makes retries safe from the frontend and between services.

## Reliable event publishing (transactional outbox)

1. In the same transaction that changes the booking state, the event is inserted into an `outbox` table.
2. A publisher reads the `outbox` table every second, publishes to SNS and marks the event as sent.
3. A confirmed booking can never exist without its event, and no event is published for a booking that was not saved.

## Simulated payments

| Test card | Result |
| --- | --- |
| `4242 4242 4242 4242` | Approved |
| `4000 0000 0000 0002` | Declined (insufficient funds) |
| `4000 0000 0000 9995` | Timeout (retry testing) |

`payment-service` never stores full card numbers: only the last four digits and the card brand.
