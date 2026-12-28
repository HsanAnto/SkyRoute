# Infrastructure Design - u7-multi-provider-search - Questions

Inputs read: `construction/u7-multi-provider-search/nfr-design/` (all designs and the review), `construction/u7-multi-provider-search/functional-design/functional-spec.md`, `inception/domain-design/components.md`, `inception/contract-design/contract-summary.md`, `infra/docker-compose/` (Compose file, stand-in files, dashboards), `scripts/`, `frontend/e2e/`, `.github/workflows/`.

Already settled and not asked again: local only on Docker Compose; no cloud resource; 384 MB heap in a 704 MB container for `search-service`; one WireMock container for each new site; k6 in a container; the complete load test on a stack of its own; a missed target blocks the pull request and is started again by hand; no alerts; no key in CI; rollback by reverting each squash commit.

## Q1. [Architect] The findings on the quality design

The review passed the design and left two major and four minor points. None changes a decision of yours:
- Major: with the two new stand-ins on, the existing checks (`verify.sh`, `measure-search.sh`, the browser tests) would fail, and the design did not say how they change (see Q2).
- Major: the check that real calls are off could have looked at your normal stack instead of the load test's own one, and the step that builds and starts that stack was missing.
- Minor: on GitHub the stack is not empty when the load test starts, so it needs routes of its own; the largest Ignav answer must be made for the test; three steps of the load test were not described (warm-up after a failing run, live details of SkyRoute Air, their measurement); and two files disagreed on where the internal header is removed.

A. Correct the six now, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint
B. Correct the six now, and keep asking about the findings of each review
C. Leave the design as it is and carry them into the code plan
X. Other (please specify)

[Answer]: A. Correct the six now, and from here on correct review findings of this Unit without asking, as long as they change no decision of yours; each correction is listed for you at the next question or checkpoint

## Q2. [Quality engineer] What the two new stand-ins answer on the routes you use today

Until U6 and U5, stand-ins answer for SkyRoute Air and SerpApi. Today's checks expect exact results from Ignav alone, for example 2 cards for Bogota to Madrid. The page that shows the other sites of a flight comes with U8.

A. No offers on today's routes, so the existing checks keep their numbers. One new route, Bogota to Barcelona, has offers from the three sites, some for the same flight; you can see it in the API and the stack check tests it
B. Offers on every route. More to see at once, but the current page shows invented sites mixed with Ignav everywhere, and about ten existing checks must change now and again in U8
X. Other (please specify)

[Answer]: A. No offers on today's routes, so the existing checks keep their numbers. One new route, Bogota to Barcelona, has offers from the three sites, some for the same flight; you can see it in the API and the stack check tests it

## Ambiguity check

- Q1: a finding that would change an earlier answer, a requirement's target or the scope is still asked.
- Q2: some checks change all the same, because a `200` no longer proves that Ignav answered. They are the restart of Redis and the stopped adapter in `verify.sh`, and two counts in `measure-search.sh`. The browser tests do not change.
- The time of the end-to-end check on GitHub could not be read here. The first pull request with the load test measures it. If it does not fit in the 20 minutes, you are asked; neither the limit nor the test is changed silently.

## Consolidated Summary Confirmation

- Containers: two new ones, the stand-ins of SerpApi and SkyRoute Air, 384 MB each, with no published port. `search-service` goes from 512 to 704 MB, with a heap of 384 MB instead of 224. The stack's limits add up to 5,824 MB of 8,192.
- Your `.env`: one line to add, `IGNAV_CALLS_ALREADY_USED=2`. Optional: switches for the two new sites, their time limits and SerpApi's limits. All have defaults, and none is a secret.
- Before turning real calls on, you switch the two new sites off in `.env` (README, first step).
- Stand-ins: no offers on today's routes; Bogota to Barcelona has offers of the three sites (Q2).
- Stack check (`verify.sh`), new: a comparison of three sites, the details of a SkyRoute Air offer, the internal header never in the answer, every query of the new dashboard, and Ignav stopped (partial answer) before all stopped (`503`).
- Load test: `scripts/load-test.sh`, with k6 in a container and its own profile. `complete` uses its own stack and needs yours stopped; `short` runs on GitHub after the browser tests.
- The complete load test builds the images from the current code. Your stack gets those images the next time you start it with `up`.
- GitHub: same workflows and gates. The end-to-end check gets the short load test, its limit stays at 20 minutes, and the measured times are kept for 30 days. No key.
- Monitoring: the dashboard "Search across providers"; Prometheus needs no change; no alerts.
- Going back: revert the squash commit of that pull request and rebuild. Counters and stored results keep their form.
- Corrected in the quality design (Q1): the existing checks that change; the order of the load test's steps, with build and start; a departure airport of its own; the largest Ignav answer; recovery after the failing run, live details and their measurement; and the two gateway filters.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
