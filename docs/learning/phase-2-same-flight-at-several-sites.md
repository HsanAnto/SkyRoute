# Phase 2 - The same flight at several sites

## What it is

A *fingerprint* is a short text made from the fields that say what something is. Two offers with the same fingerprint are the same flight, whoever sells them. Comparing fingerprints is much cheaper than comparing every offer with every other.

*Weighted scoring* gives each result one number from several values, each with its own importance.

## Why SkyRoute uses it

Three sites sell many of the same flights. A traveler wants to see each flight once, at its cheapest price, with the other sites beside it. After that the page needs an order, and "cheapest" alone puts a trip of 30 hours first.

## How it is implemented here

- `ItineraryKey` joins the carrier, the flight number and the local departure to the minute of every flight, in order, in both directions. It exists since phase 1; now zeros at the start of the number are ignored, so `IB0123` and `IB123` are the same.
- The price, the site, the cabin name and the arrival are not part of it. A different return makes a different key.
- It uses the carrier the ticket is sold under. A flight sold under two numbers therefore shows as two cards.
- An offer whose carrier or number has an unusual form is never grouped. It is still shown, because it can be bought, and it is counted, so that a site which writes another form is seen.
- `OfferGrouping` puts the offers into a map by key. The cheapest one becomes the card and every other site appears once.
- `BestScore` compares each value with the best one in the same answer: `60 x price / lowest price + 30 x duration / shortest duration + 10 x (1 + stops) / (1 + fewest stops)`. Lower is better.
- Comparing with the best value and not with the worst keeps the order stable: one very expensive offer does not change the scores of the others.
- It uses decimal numbers with 6 places, never floating point, so the same offers always give the same order.
- Every tie ends with the offer ID. The order never depends on which site answered first.

An example, with a lowest price of 500, a shortest trip of 600 minutes and a direct flight in the answer:

| Offer | Price | Minutes | Stops | Score |
| --- | --- | --- | --- | --- |
| A | 500 | 900 | 1 | 60 + 45 + 20 = 125 |
| B | 600 | 600 | 0 | 72 + 30 + 10 = 112, so it comes first |

## How it is tested

`OfferGroupingTest`, `BestScoreTest` and `SearchTagsTest`, written before the code: the same flights, another date, another return, zeros at the start, unusual forms, the same site twice, every tie, one very expensive offer, one offer with three tags and no offers. Another test gives the results of the three sites in every order and expects the same answer.

## Spike

There was no spike for this one. The fingerprint works since phase 1 and the rest is plain Java without a new library, so the tests written first answer the same questions.
