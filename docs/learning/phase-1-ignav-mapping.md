# Phase 1 - Mapping Ignav's answers

## What it is

An *anti-corruption layer* translates another company's data into our own words at the border, so their format never reaches the rest of the system. *Streaming* a JSON answer means reading it piece by piece from the network instead of loading it whole and then looking at it.

## Why SkyRoute uses it

Ignav has its own names, optional fields and errors, and SkyRoute compares it with other providers through one contract (C2, ADR 0002). An Ignav answer can be large: 20 searches at once with 5 MB each would be 100 MB of text, and several times that as objects, in a heap of 384 MB at most.

## How it is implemented here

- `IgnavClient` reads the array `itineraries` one element at a time. Each element becomes an `Itinerary`, and only what the offer needs is kept.
- `ItineraryMapper` turns an itinerary into an offer or a reason to leave it out. It never throws, so one bad itinerary does not discard the others.
- Prices are read as `BigDecimal`, with the exact digits Ignav sent, and rounded half-even to 2 decimals. No `double` is involved.
- The local times have no zone and are kept as they are. A missing duration is worked out from the UTC times; without them the itinerary is left out, because subtracting two local times in different zones gives a wrong answer.
- Reading stops after 5 MB. An answer that breaks in the middle is unreadable as a whole.

## How it is tested

`ItineraryMapperTest`, `OfferFingerprintTest` and `OfferSelectionTest` for the rules, written before the code. `IgnavClientTest` for reading: malformed, cut off, over 5 MB and slow bodies. `scripts/measure-search.sh` runs 20 large answers at once on the real containers.

## Spike

The spike asks whether the published answers map to C2 with no guess, and whether 5 MB can be read one itinerary at a time.

### Outcome (run 2026-12-22)

Jackson 3 as managed by Spring Boot 4.2.1, Java 25, invented answers in the published format.

| Amount in the JSON | Read as `BigDecimal` | With the default settings |
| --- | --- | --- |
| `1000.10` | 1000.10 | 1000.1 |
| `1e3` | 1000 | 1000.0 |
| `1234567890123.455` | 1234567890123.455 | 1234567890123.455 |

- The default goes through `double`. These values survived it, but nothing guarantees that, so the reader asks for `BigDecimal` explicitly.
- A one-way trip simply has no `inbound`. The UTC times, zones, aircraft and carrier names can be `null`, and the duration of a leg can be missing: each case is visible and needs no guess.
- `LocalDateTime` reads `2027-01-20T15:35:00` and `2027-01-20T15:35`, and refuses a time with `Z` or an offset. That is what we want: such a value would not be a local time.
- A cut-off answer, and text after the end of the JSON, both give an exception.

20 answers of 5.2 MB (2,501 itineraries each) read at the same time:

| Way of reading | Heap limit | Result | Highest heap use, garbage included |
| --- | --- | --- | --- |
| One itinerary at a time | 384 MB | 20 of 20 | 135 MB |
| Whole tree | 384 MB | 20 of 20 | 214 MB |
| One itinerary at a time | 128 MB | 20 of 20 | 103 MB |
| Whole tree | 128 MB | 19 of 20, one `OutOfMemoryError` | 124 MB |

The spike used only the published specification. How real answers look, for example how large they are, is known only after the demo with a real key.
