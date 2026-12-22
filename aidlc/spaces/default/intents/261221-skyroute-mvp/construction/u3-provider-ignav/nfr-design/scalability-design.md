# Scalability Design - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-requirements/scalability-requirements.md` and `tech-stack-decisions.md`, `construction/u3-provider-ignav/functional-design/functional-spec.md` and `rules.md` (BR3.1, BR3.3, BR3.8), `inception/contract-design/contract-summary.md` (C1, C2), `nfr-design-questions.md`.

## Design per requirement

| ID | Design |
| --- | --- |
| NFR16.2 | After mapping, a domain rule removes repeated IDs, then keeps the 200 cheapest, or the first 200 when there is more than one currency. The answer keeps Ignav's order. The number left out goes to the log and the metric |
| NFR16.3 | Limits per field (below). The size check of U2 stays as the last guard: a result over 1 MB is not stored and its offers show no link on request |
| NFR16.4 | Nothing new: 50 gateway connections, 50 call places and virtual threads leave room above 20 |
| NFR16.5 | The place is taken after the claim and before the reservation, for links as for searches |
| NFR16.6 | The adapter has no state. Claims and links are in Redis and their scripts run there, so two instances behave as one |
| NFR16.7 | Every write sets its expiry in the same command. A link is at most 2048 characters plus about 100 of JSON |

## Largest stored search

| Field | Limit |
| --- | --- |
| Offers | 200 |
| Booking token | 2048 characters |
| Flights in one direction | 4 |
| Airline and aircraft names | 60 characters, cut |
| Airline code, flight number | 3 and 8 characters; an itinerary past them is left out as unreadable |
| Airport code | 3 letters |

A result with every field at its limit takes 0.95 MB, computed with a generated example; the limit is 1,048,576 bytes. Names with many accented letters take more bytes and could pass it in theory. The guard of NFR16.3 then applies.

## Entries in Redis

| Entry | Key | Content | Expiry |
| --- | --- | --- | --- |
| Stored search | `search:v2:{provider}:{fingerprint}` | `storingId`, then JSON with the passengers, `expiresAt` and the offers with their tokens | 30 minutes |
| Stored link | `search:link:v1:{provider}:{fingerprint}:{offer hash}` | `storingId`, then JSON with `available` and the link | That of its search |
| Claim | `search:claim:v1:{provider}:{storingId}:{offer hash}` | State, holder and, for `NOT_STARTED`, which `503` to answer | 6 s running, 5 s ended |
| Counters | `quota:{provider}` | Unchanged | None |

- The clear command of the README removes `search:*`, so it covers the first three and never the counters.
- Entries of `search:v1:` are not read any more and end within 30 minutes.
- When Redis is full it removes the entries closest to expiring, so claims may go first. A press then answers as a failed lookup, and its call stays counted.

## Capacity thresholds

| Resource | Expected | Limit |
| --- | --- | --- |
| Stored search | About 50 KB; not known until the real-key demo | 1 MB |
| Stored searches at once | Tens | 80 to 1,000, by size |
| Real calls | At most 30 a day | Daily cap |

## Not designed here

Automatic scaling and load balancing have no use on one laptop. Two equal searches at the same moment still make two calls, as in U2; only link lookups are joined, because people press twice.
