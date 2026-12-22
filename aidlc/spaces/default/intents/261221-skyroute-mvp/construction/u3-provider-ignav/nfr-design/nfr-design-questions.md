# NFR Design - u3-provider-ignav - Questions

Inputs read: `construction/u3-provider-ignav/nfr-requirements/` (all files and the review), `construction/u3-provider-ignav/functional-design/` (all files), `inception/contract-design/contract-summary.md`, the code and settings of `provider-ignav`, `search-service` and `api-gateway`, `infra/docker-compose/docker-compose.yml`, `scripts/verify.sh` and `scripts/measure-search.sh`.

Already settled and not asked again: one switch for real calls; links share the counters and the 50 call places with searches; time limits of 3.7 s and 3.2 s with Resilience4j; claims and links in Redis; at most 200 offers; no retry or circuit breaker before phase 2.

## Q1. [Architect] The findings on the quality requirements

The review passed them and left 2 major and 5 minor points. The major ones: two old settings (`IGNAV_SEARCH_PATH` and `IGNAV_API_KEY_HEADER`) could still send a real call and the key to another address; and the check scripts could spend real calls when you have real calls on (Q2). The minor ones: the memory check needs a large answer; the size limit needs a maximum of flights per offer; one sentence about failed presses is too strong; one metric result is missing from the rules; and one test must be split between the two services.

A. Correct all seven in the requirements now and design them here. The two old settings are removed, and offers with more than 3 stops in one direction are left out, so that 200 offers always fit
B. Leave the requirements as they are and only cover the findings in this design
X. Other (please specify)

[Answer]: A. Correct all seven in the requirements now and design them here. The two old settings are removed, and offers with more than 3 stops in one direction are left out, so that 200 offers always fit

## Q2. [Operations engineer] The check scripts when real calls are on

`scripts/verify.sh` and `scripts/measure-search.sh` run searches on your local stack. If real calls are on in your `.env`, one full run of both would spend about 25 of the 1,000 free calls.

A. The scripts stop before any search and say how to go back to the stand-in. Nothing changes in your stack
B. The scripts switch the adapter to the stand-in by themselves, and leave it there at the end. More comfortable, but your stack is no longer on real calls after a check
X. Other (please specify)

[Answer]: A. The scripts stop before any search and say how to go back to the stand-in. Nothing changes in your stack

## Ambiguity check

- Q1 and the size limit: 200 offers with 2048-character tokens, eight flights each and names of at most 60 characters take about 0.95 MB, under the 1 MB limit. Longer names are cut at 60 characters.
- Q2 covers everything that searches on the local stack. There are no Playwright tests yet; the ones U4 adds must stop in the same way. In CI there is no `.env`, so nothing changes there.
- Q2, when the mode is not known (container missing or another value): the scripts stop too.

## Consolidated Summary Confirmation

- Real calls: Ignav's address, its paths and the name of the key header are fixed in the code. `IGNAV_SEARCH_PATH` and `IGNAV_API_KEY_HEADER` are removed. Redirects are never followed (Q1).
- Key: only the part of the adapter that talks to the real Ignav receives it. The stand-in part cannot see it. Our correlation ID and trace headers are not sent to Ignav.
- Check scripts: `verify.sh` and `measure-search.sh` stop before any search when real calls are on, or when they cannot tell, and say how to go back. The Playwright tests that U4 adds must do the same (Q2).
- Reservation: a link lookup takes one of the 50 call places, then reserves, then calls, exactly like a search, and uses the same two Redis scripts. No other code can call the adapter.
- One call for many presses: a small Redis script gives the lookup to exactly one press. The others check every 100 ms and get the same answer. If the first one dies, its mark disappears within 6 s.
- Redis: links and marks start with `search:`, so the documented clear command removes them, and they always expire. Stored searches change format; old ones are ignored.
- Forgotten offer: the stored search is deleted only if it is still the same one, so a newer search is never lost.
- Memory: the adapter reads Ignav's answer one itinerary at a time instead of loading it whole. The check runs 20 searches at once with answers of almost 5 MB inside the 384 MB heap (Q1).
- Size: offers with more than 3 stops in one direction are left out and logged; airline and aircraft names are cut at 60 characters (Q1).
- Time limits: settings with safe defaults in Compose; `verify.sh` checks that each inner limit is shorter than the next.
- Failures: every way a call can end has one fixed result for the traveler and for the counters, tested one by one. No retry and no circuit breaker until phase 2; both will go in the same two classes.
- The other points of the review are corrected in the requirements and in the functional rules (Q1).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
