# Test Results - phase 1 (U1 to U4)

Run on 2026-12-22 on the owner's Windows 11 machine, on `main` at `4745e94`, with real Ignav calls off except for the demo. Commands come from `build-instructions.md`, `integration-test-instructions.md` and each Unit's `unit-test-instructions.md`.

**Result: every command passed, and every target is met since the fix of F-1 was merged.** The three checks by hand passed later the same day (F-2), and a second round of real calls showed that our time limits are too short for Ignav.

## Build

| Command | Exit | Result |
| --- | --- | --- |
| `spotless:check verify` in `services/api-gateway` | 0 | Tests, formatting and coverage limits pass |
| `spotless:check verify` in `services/search-service` | 0 | Same |
| `spotless:check verify` in `providers/provider-ignav` | 0 | Same |
| `npm --prefix frontend run lint` | 0 | All files pass |
| `npm --prefix frontend run format:check` | 0 | All files pass |
| `npm --prefix frontend run build` | 0 | Start files 470.10 kB (limit 1 MB), 117.59 kB compressed |
| `node frontend/scripts/check-index.mjs` | 0 | No script inside the page |

## Tests

| Suite | Total | Passed | Failed | Skipped | Runs in |
| --- | --- | --- | --- | --- | --- |
| api-gateway | 78 | 78 | 0 | 0 | JVM |
| search-service | 521 | 521 | 0 | 0 | JVM, real Redis |
| provider-ignav | 354 | 354 | 0 | 0 | JVM |
| Frontend (24 files) | 346 | 346 | 0 | 0 | jsdom, not a browser |
| Browser tests | 54 | 54 | 0 | 0 | Chromium and Firefox |
| Start check of the browser tests | 5 | 5 | 0 | 0 | Node |
| **Total** | **1,358** | **1,358** | **0** | **0** | |

The narrower commands of the Units select classes of these same suites, so each test ran once, inside the full command. `scripts/test-require-stand-in.sh` also passed all its cases.

## Coverage

The full-suite commands above, line coverage (JaCoCo `target/site/jacoco/jacoco.csv`; Vitest v8 for the frontend).

| Part | Whole | Domain package | Floors |
| --- | --- | --- | --- |
| api-gateway | 202/211 = 95.7% | 20/21 = 95.2% | 70% and 80%: met |
| search-service | 1893/1954 = 96.9% | 593/610 = 97.2% | met |
| provider-ignav | 880/906 = 97.1% | 306/309 = 99.0% | met |
| Frontend | 1269/1305 = 97.2% (branches 96.6%, functions 93.0%) | limits of `vitest.config.ts` pass | met |
| Whole project | 4244/4376 = 97.0% | | mvp floor 80%: met |

## Whole stack: `bash scripts/verify.sh`

Exit 0 in 42 s on the running stack, all checks passed.

| Check | Result |
| --- | --- |
| Time limits | Search 3700 < 4000 < 5000 ms; link 3200 < 3500 < 5000 ms |
| Memory limits | 4,864 MB of 8,192 MB |
| Search, trace, stored answer, details, links | Pass; one trace with the gateway, `search-service` and the adapter after 5 s |
| Redis restart | Counter kept; searches work 1 s after Redis is healthy |
| Adapter stopped | `503 /problems/no-provider-available`; a known link still answers |
| Memory in use | `search-service` 352 of 512 MB, adapter 219 of 512 MB, gateway 277 of 512 MB, frontend 5 of 64 MB, stand-in 341 of 384 MB |

The local stack was already running, so this was not a cold start. The cold start is the `e2e.yml` run of pull request 20 on an empty machine: `scripts/verify.sh`, which fails when a budget is passed, succeeded in 93 s in total.

## Speed and load: `bash scripts/measure-search.sh`

| Measurement | p50 | p95 | Max | Target |
| --- | --- | --- | --- | --- |
| Cached search (100) | 5 ms | 8 ms | 9 ms | p95 under 300 ms |
| Airports (100) | 4 ms | 5 ms | 8 ms | p95 under 200 ms |
| Offer details (100) | 5 ms | 6 ms | 6 ms | p95 under 200 ms |
| Known booking link (100) | 5 ms | 6 ms | 15 ms | p95 under 200 ms |
| 20 searches at once | 1,529 ms | 1,536 ms | 1,543 ms | under 4,800 ms |
| Cached search, 200 offers (100) | 9 ms | 12 ms | 17 ms | p95 under 300 ms |
| Offer details, 200 offers (100) | 8 ms | 11 ms | 18 ms | p95 under 200 ms |
| Adapter's own work, 200 offers (20) | | at most 28 ms | | p95 under 100 ms |
| 20 answers of 5 MB at once | | | 2,552 ms | 17 answered (at least 15), no memory error |

In Chromium: first opening 293 kB (limit 500 kB); 20 cards of 200 offers in 33 ms (limit 1 s); "Show more" in 45 ms (limit 200 ms).

## Demo with the real Ignav

BOG to MAD, one way, 20 February 2027, 1 adult, Economy, USD, from `http://localhost:4200`.

| | First search | Same search again |
| --- | --- | --- |
| Answer | 200, 50 offers, not from the store | 200, the same 50 offers, from the store |
| Time | 3,779 ms | 59 ms |
| Correlation ID | `5ab3215b-33ac-415f-8fc3-b4fb43b7d217` | `5d10224f-4a28-4d62-a91b-ba38e3ff9c37` |
| Real calls counted | 1 | still 1 |

- Prices from USD 689.00 (Air Canada, 2 stops) to USD 1,589.00; nonstop from USD 768.00 (Avianca).
- One real call in total. SkyRoute's counter then read 1 of the 1,000 free calls, and it stops at 900.
- The trace holds no `https` address, no token and no key.
- Real calls were switched off afterwards and confirmed off, before and after the runs above.

**The first search almost failed.** In its trace the call to Ignav took 3,579 ms and the adapter gives up at 3,700 ms: 121 ms to spare. A slower answer would show "no provider available" and still count against the allowance. It is one measurement, so nothing can be said yet about how often this would happen.

## Second round with the real Ignav

The three checks still pending in `providers/provider-ignav/README.md`, one call each, on 2026-12-22. The limits were not changed.

| Check | Answer | Call to Ignav | Our limit | Correlation ID |
| --- | --- | --- | --- | --- |
| BOG to MAD, 2 adults, USD | 200, 35 offers | 3,628 ms | 3,700 ms | `9867779a-e5bb-400a-9f67-b9be80a9a10b` |
| BOG to MAD, round trip, 1 adult, COP | 503, we stopped waiting | over 3,700 ms | 3,700 ms | `4b002de3-53f1-4c3b-8d9e-859c405add48` |
| Booking link of the first offer | 503, we stopped waiting | over 3,200 ms | 3,200 ms | `64259f12-faac-4cf0-b076-4a647c89729c` |

- **The price is the total for all travelers.** The 35 flights are also in the search for 1 adult: 33 cost exactly twice as much, the other two 2.07 and 2.15 times.
- **The round trip in COP and the booking link are still unproven.** The fourth call allowed was not used: with the same limits it would probably end the same way.
- SkyRoute's counter went from 1 to 2 calls, plus 2 failed. Four real calls were made in total. Ignav may have charged the two we stopped waiting for; only its account page can tell.
- Real calls were switched off afterwards and confirmed off, and the stored results were cleared.

## Other checks

| Check | Result |
| --- | --- |
| Trivy, four images | 0 CRITICAL. HIGH with a fix: 2 in each Java image (Ubuntu `login`, `passwd`), 9 in the frontend image (Alpine `busybox`) |
| `npm --prefix frontend audit --omit=dev` | 0 vulnerabilities |
| Container of the frontend | All checks passed: headers, compression, cache rules, missing files, refused addresses, 127.0.0.1 redirect |
| axe in Chromium, 5 pages, light and dark | Nothing serious or critical |
| Secrets | `infra/docker-compose/.env` is ignored and not tracked; gitleaks green on `main` |
| Unfinished marks, emojis | None in project code |
| GitHub, `main` at `4745e94` | All workflows green |
| GitHub, pull request 20 | All checks green. `e2e.yml` took 5 minutes of its 20 |
| Required checks on `main` | All seven are required by the ruleset |
| SonarCloud, `main` | Quality gate passes: 0 bugs, 0 vulnerabilities, 95.5% coverage. 97 maintainability issues, **6 of them with severity Blocker** |

## Preparation for the checks by hand

These captures in Chromium do not replace the person's check.

| Check | Seen |
| --- | --- |
| 200% zoom, as a window of 640 by 360 at double density | No sideways scrolling on the form with errors or on the results |
| Grayscale, with the browser's color blindness emulation | Errors have their own words under each field; buttons and prices stay readable |

## Target Verification Matrix

In `build-and-test-summary.md`.

## Failures

No command failed. These targets keep the stage from passing.

### F-1. Six SonarCloud issues of severity Blocker (NFR12.2 of U1 to U3, NFR12.3 of U4): solved

The requirement says "no blocking SonarCloud issues". The gate, which is what CI enforces, looks at ratings and lets them through. None is a bug.

| Rule | Where | Unit |
| --- | --- | --- |
| java:S1845, two names that differ only in capitals | `Money.java:15`, `RedisAccess.java:53`, `QuotaGauges.java:36` in `search-service` | U2 |
| Same | `Money.java:14` in `provider-ignav` | U3 |
| typescript:S2699, test without a visible assertion | `booking-link.service.spec.ts:155`, `e2e/start-check/first-test/first-test.spec.ts:5` | U4 |

Root cause: generated code and tests, so it is not repaired in this stage. The two tests do fail when they should (one through its request helper, the other through the file it writes), but the assertion is not written in them.

Fix: the owner asked for it on 2026-12-22. The four private fields are renamed and the two assertions written on `fix/sonar-blocker-issues`. Merged as pull request 21; SonarCloud shows no open Blocker issue on `main` at `9c7134a`.

### F-2. Three checks by hand (NFR14.3, NFR14.4, NFR14.5): solved

The owner did the NVDA, 200% zoom and grayscale checks and reported on 2026-12-22 that all three passed.

## Risk found: the time limit for Ignav

Not a missed target: every limit works as designed. But they do not fit the real Ignav: of four real calls, two succeeded with 121 ms and 72 ms to spare, and two were cut. How long the cut ones needed is unknown, so no final value can be chosen from these data. Ignav's public documentation was searched for a response time and none was found.

| Option | Effect | Impact |
| --- | --- | --- |
| **Measure first (recommended)**: for one local run, 8 s in the adapter, 8.3 s in `search-service` and 9.5 s in the gateway, through the existing variables; about 5 real calls | Shows how long Ignav really takes and finishes the two pending checks. The final limit is chosen from that | Effort small, no code. Cost: about 5 calls. Risk: none for the project; nothing is committed |
| Raise the limits now, for example 6 s, 6.3 s and 7.5 s | Probably enough, but a guess | Effort: settings, tests and documents. Risk: may need a second change |
| Keep 3.7 s and 3.2 s | Nothing changes | Real searches and links keep failing often, and may still use the allowance |

**Decided on 2026-12-22, after the measurement.** Five more real calls took 3.1 s (one way), 7.5 s and 7.6 s (round trips), and 2.9 s and 3.3 s (booking links). The owner approved these values, merged as pull request 22:

- Limits: 12 s for a search and 6 s for a link in the adapter, 12.3 s and 6.3 s in `search-service`, 13.5 s in the gateway, 15 s in the browser. A service that stops gives its requests 14 s, and Compose waits 20 s.
- Targets (NFR1): 95% of the searches under 5 s one way and under 10 s round trip; a stored answer stays at 300 ms.
- A call that was sent counts against the allowance, also when it times out (ADR 0007). Two timed-out calls of this day were given back under the former rule: Ignav received 9 calls and SkyRoute counts 7.
- Five calls are too few to prove a 95% target. The dashboard "Ignav response times" collects the time of every real search by trip type.

Any final limit above the former ones also touches: the 5 s target for searches (NFR1), which a slow Ignav may break; the 5 s that a service waits for running requests when it stops; the browser's 10 s, which must stay the longest; and U7, whose deadline for partial results builds on these limits.
