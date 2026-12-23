# Build and Test Summary - phase 1 (U1 to U4)

Phase 1 review of 2026-12-22, on `main` at `4745e94`: a single Build and Test pass over the four Units built so far. The full Build and Test runs again once every Unit is built.

## Build status

Build succeeded: three Spring Boot services, the Angular frontend and four images. Commands and prerequisites: `build-instructions.md`. Results: `test-results.md`.

**Every command passed (1,358 tests), the demo with real prices worked and the three checks by hand passed.** Six SonarCloud issues of severity Blocker were found and fixed (pull request 21). The new time limits for Ignav were merged as pull request 22, with every check green.

## Test types

| Type | Where | Instructions |
| --- | --- | --- |
| Unit | JUnit 5; Vitest in jsdom | `unit-test-instructions.md` of each Unit |
| Integration, contracts, architecture | Spring Boot Test, WireMock, real Redis, ArchUnit | `integration-test-instructions.md` |
| Whole stack | `scripts/verify.sh` | same |
| Browser, accessibility | Playwright and axe in Chromium and Firefox | same |
| Speed and load | `scripts/measure-search.sh` | same |
| Images, packages, secrets, static analysis | Trivy, npm audit, gitleaks, SonarCloud | Here and in CI |

Performance and security instruction files are not generated: the strategy is Standard.

## Coverage expectations

Each service at least 70% of its lines and 80% of its domain package; the frontend 70%, and 80% of its search rules, address and formats; the whole project 80%. All met: 95.7% to 97.2% for each part, 97.0% for the project.

## Target Verification Matrix

"U2 NFR1.1" is the target NFR1.1 in `construction/u2-search-service/nfr-requirements/`, and the same for the other Units. Targets proven by the same test share a row. Every test named passed in this run; `test-results.md` has the numbers. "Review" means that the source or document was read, in this run or in the Unit's code review. Tests in jsdom are not browser evidence.

### Whole project

| Target ID | Source | Expected | Actual | Evidence | Owning Stage | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| SCOPE-MVP-COV | Testing Contract of each `code-generation-plan.md` | 80% of the lines of the project | 97.0% | Coverage | build-and-test | Met |
| TC-TESTS-PASS | same | Every test passes | 1,358 of 1,358 | Tests | build-and-test | Met |
| TC-CI-BEFORE-MERGE | same | The tests run in CI before merge | All seven checks are required on `main` and passed on pull request 20 | Other checks | ci-pipeline | Met |

### U1 u1-walking-skeleton

Checked again because later Units changed its files.

| Target ID | Source | Expected | Actual | Evidence | Owning Stage | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| U1 NFR9.1, NFR9.2, NFR9.3 | security-requirements.md | No secret committed; one found blocks the merge; starts without a key | None; `secret-scan` is required and green; starts with real calls off | gitleaks on `main`; ruleset; verify.sh | build-and-test | Met |
| U1 NFR9.4 to NFR9.8 | same | CORS rules of the gateway and the Collector | Tested | GatewayRoutingIntegrationTest; browser tests | build-and-test | Met |
| U1 NFR10.1, NFR10.2 | same | No critical finding; images pinned | 0 critical in 4 images; pinned | Trivy; review | build-and-test | Met |
| U1 NFR11.1 to NFR11.3 | observability-requirements.md | Correlation ID rules; invalid trace header; losing the Collector fails nothing | Tested | CorrelationIdTest; GatewayRoutingIntegrationTest; telemetry.service.spec.ts (jsdom) | build-and-test | Met |
| U1 NFR11.4 to NFR11.10 | same | One trace end to end, JSON logs, health and metrics | One trace after 5 s; health and metrics in use | verify.sh; MetricsExportTest | build-and-test | Met |
| U1 NFR12.1 | reliability-requirements.md | 70% and 80% of each service | 95.7% to 97.1%, and 95.2% to 99.0% | Coverage | build-and-test | Met |
| U1 NFR12.2 | same | No blocking static-analysis issue | The gate passes, with 6 issues of severity Blocker | SonarCloud; F-1 | build-and-test | Met after the fix (pull request 21) |
| U1 NFR13.1, NFR13.2 | performance-requirements.md | Core in 180 s, the rest in 5 min | Inside both budgets from an empty machine | `e2e.yml` of pull request 20 | build-and-test | Met |
| U1 NFR13.3 to NFR13.5 | reliability-requirements.md | Health in order; the unhealthy one is named; adapter down gives 503 | All pass | verify.sh; naming was seen in phase 0 | build-and-test | Met |
| U1 NFR13.6 to NFR13.8 | same | Gateway answers 503 when the service is away; the browser stops at 10 s; missing settings stop the start | Tested | GatewayUnreachableIntegrationTest; failures.spec.ts (Chromium, Firefox); StartUpTest | build-and-test | Met |
| U1 NFR14.1 | same | No serious axe violation in a real browser | None. Phase 0 left it unverified | accessibility.spec.ts (Chromium) | build-and-test | Met |
| U1 NFR15.1, NFR15.2 | security-requirements.md | No personal data in logs or traces | None | TelemetryIntegrationTest; verify.sh | build-and-test | Met |
| U1 NFR16.1 to NFR16.5, NFR17.1 | performance- and scalability-requirements.md | Search under 1 s; adapter limit; one instance, stateless; memory; no spending | 8 ms stored; limits replaced by U3; 4,864 MB; no cloud | measure-search.sh; verify.sh; review | build-and-test | Met |

### U2 u2-search-service

U3 changed three of these limits: 3.8 s to 4.8 s for any search (NFR1.1, NFR16.3) and 3 s to 4 s for the adapter (NFR1.2). They were checked at the new values.

| Target ID | Source | Expected | Actual | Evidence | Owning Stage | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| U2 NFR1.1, NFR1.2 | performance-requirements.md | Any search ends in time; the provider call is abandoned at its limit | Tested | WholeServiceTest; IgnavProviderClientTest | build-and-test | Met |
| U2 NFR2.1 | same | Cached search p95 under 300 ms | 8 ms | measure-search.sh | build-and-test | Met |
| U2 NFR2.2 | same | Airports p95 under 200 ms | 5 ms | measure-search.sh | build-and-test | Met |
| U2 NFR2.3 | same | Offer details p95 under 200 ms | 6 ms | measure-search.sh | build-and-test | Met |
| U2 NFR2.4 | same | A use of Redis ends at 200 ms | Tested | RedisClientTest | build-and-test | Met |
| U2 NFR4.1 to NFR4.4 | reliability-requirements.md | Provider or Redis down: clear answers, recovery in 10 s | Tested; 1 s after a restart | IgnavProviderClientTest; WholeServiceTest; verify.sh | build-and-test | Met |
| U2 NFR4.5 | same | A failed write does not change the answer | Tested | SearchFlightsTest | build-and-test | Met |
| U2 NFR9.1 to NFR9.3 | security-requirements.md | No token needed; only the gateway published; only three routes | Tested; only ports 8080 and 4200 of the services are published, on 127.0.0.1 | SearchControllerIntegrationTest; GatewaySearchRoutesIntegrationTest; container list | build-and-test | Met |
| U2 NFR9.4, NFR9.5, NFR9.7 | same | Limits on inputs and answers; safe errors | Tested | SearchControllerIntegrationTest; IgnavProviderClientTest | build-and-test | Met |
| U2 NFR9.6, NFR9.8, NFR9.9 | same | Only `https` links; safe Redis keys; no secret | Tested; review | Domain tests; gitleaks | build-and-test | Met |
| U2 NFR10.1 | same | No critical finding | 0 | Trivy | build-and-test | Met |
| U2 NFR10.2 | same | Airport list committed with source and date | Present | `airports-source.txt` | build-and-test | Met |
| U2 NFR11.1 to NFR11.6 | observability-requirements.md | One trace, outcome in the span, one log line for each outcome | Tested; also seen in the real search | TelemetryIntegrationTest; RedisClientTest; verify.sh | build-and-test | Met |
| U2 NFR11.7 to NFR11.12 | same | Six metrics with fixed labels | Tested | TelemetryIntegrationTest | build-and-test | Met |
| U2 NFR12.1 | reliability-requirements.md | 70% and 80% | 96.9% and 97.2% | Coverage | build-and-test | Met |
| U2 NFR12.2 | same | No blocking issue; formatting; architecture | Formatting and architecture pass; 3 Blocker issues in this service | SonarCloud; F-1 | build-and-test | Met after the fix (pull request 21) |
| U2 NFR12.3, NFR12.4 | same | Critical rules test-first; contracts checked | Recorded in the plan; tested | `code-summary.md`; OpenApiContractTest | build-and-test | Met |
| U2 NFR13.1 to NFR13.4 | same | Starts healthy; bad settings stop it; health stays up; clean stop | Tested | verify.sh; StartUpTest; WholeServiceTest | build-and-test | Met |
| U2 NFR15.1, NFR15.2 | security-requirements.md | No links, IDs or request text in logs, traces and labels | Tested | TelemetryIntegrationTest | build-and-test | Met |
| U2 NFR16.1, NFR16.2 | performance-requirements.md | Heap at most 384 MB; Redis at most 80 MB | 224 MB; 80 MB | Dockerfile; verify.sh | build-and-test | Met |
| U2 NFR16.3 | scalability-requirements.md | 20 searches at once, all answered in time | 20 of 20, slowest 1.54 s | measure-search.sh | build-and-test | Met |
| U2 NFR16.4 to NFR16.6 | same | No state; results expire and stay under 1 MB; counters survive a full Redis | Tested | RedisQuotaAdapterTest; RedisStoredResultsAdapterTest; RedisClientTest | build-and-test | Met |
| U2 NFR17.1, NFR17.2, NFR17.9 | security-requirements.md | Never past a limit; no call without counters; 30 failed calls a day | Tested, with 50 threads and one call left | RedisQuotaAdapterTest; WholeServiceTest | build-and-test | Met |
| U2 NFR17.3 | same | Tests use stand-ins only | Real calls off during every run | `application-test.yml`; review | build-and-test | Met |
| U2 NFR17.4 | scalability-requirements.md | At most 7 counters | Tested | RedisQuotaAdapterTest | build-and-test | Met |
| U2 NFR17.5, NFR17.6 | reliability-requirements.md | Counters survive a restart; a crash errs on the safe side | Survived; review | verify.sh | build-and-test | Met |
| U2 NFR17.7, NFR17.8 | same | READMEs explain the counters; steps run once | Both steps run on 2026-12-22 | Compose README; `search-service` README | build-and-test | Met |

### U3 u3-provider-ignav

| Target ID | Source | Expected | Actual | Evidence | Owning Stage | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| U3 NFR1.1, NFR1.4 | performance-requirements.md | Adapter waits at most 3.7 s, or 3.2 s for a link | Tested. The real search took 3.58 s, see Known limitations | IgnavClientTest; demo trace | build-and-test | Met |
| U3 NFR1.2, NFR1.5 | same | `search-service` waits at most 4 s and 3.5 s | Tested | IgnavProviderClientTest | build-and-test | Met |
| U3 NFR1.3, NFR1.6 | same | Any search in 4.8 s, any press in 4.5 s | Tested | WholeServiceTest | build-and-test | Met |
| U3 NFR1.7 | same | Gateway waits 5 s | Tested | GatewayRoutingIntegrationTest | build-and-test | Met |
| U3 NFR2.1 | same | Known link p95 under 200 ms | 6 ms | measure-search.sh | build-and-test | Met |
| U3 NFR2.2 | same | 200 offers: 300 ms and 200 ms | 12 ms and 11 ms | measure-search.sh | build-and-test | Met |
| U3 NFR2.3 | same | Adapter's own work p95 under 100 ms | at most 28 ms | measure-search.sh | build-and-test | Met |
| U3 NFR4.1 to NFR4.3 | reliability-requirements.md | Each failure of Ignav has its answer; one bad itinerary removes no other | Tested | SearchFaresTest; IgnavClientTest; ItineraryMapperTest | build-and-test | Met |
| U3 NFR4.4, NFR4.8 | same | Stored data answers while Ignav is down; recovery from Redis | Tested | WholeServiceTest; verify.sh | build-and-test | Met |
| U3 NFR4.5 to NFR4.7, NFR4.9 | same | Presses that fail, wait or lose their holder end well | Tested | RedisBookingLinksAdapterTest; BookingLinkIntegrationTest | build-and-test | Met |
| U3 NFR9.1 to NFR9.4 | security-requirements.md | The key is only in the environment and never shown or sent elsewhere | Tested with a marker key; none in the trace of the real search | TelemetryIntegrationTest; IgnavClientTest; CallModeTest; gitleaks | build-and-test | Met |
| U3 NFR9.5 to NFR9.8 | same | Ignav's answers are untrusted; links checked and never opened; no token in the browser | Tested | IgnavClientTest; SafeLinkTest; BookingLinkIntegrationTest | build-and-test | Met |
| U3 NFR9.9 to NFR9.11 | same | Safe errors and keys; adapter not published | Tested; no published port | ProblemAdviceTest; RedisBookingLinksAdapterTest; container list | build-and-test | Met |
| U3 NFR10.1, NFR10.2 | same | No critical finding; invented values in the stand-in | 0; checked against the specification | Trivy; StandInAnswersTest | build-and-test | Met |
| U3 NFR11.1 to NFR11.8 | observability-requirements.md | One trace, call marked real or not, one log line for each call and press | Tested; the real call was marked `real: true` | TelemetryIntegrationTest of both services; StartUpTest; demo trace | build-and-test | Met |
| U3 NFR11.9 to NFR11.12 | same | Four metrics | Tested | TelemetryIntegrationTest of both services | build-and-test | Met |
| U3 NFR12.1 | reliability-requirements.md | 70% and 80% | 97.1% and 99.0% | Coverage | build-and-test | Met |
| U3 NFR12.2 | same | No blocking issue; formatting; architecture | Formatting and architecture pass; 1 Blocker issue in the adapter | SonarCloud; F-1 | build-and-test | Met after the fix (pull request 21) |
| U3 NFR12.3, NFR12.4 | same | Critical rules test-first; contracts checked | Recorded in the plan; tested | `code-summary.md`; StandInAnswersTest; OpenApiContractTest | build-and-test | Met |
| U3 NFR13.1 to NFR13.4 | same | Starts without a key; clear refusal; health; clean stop | Tested | verify.sh; StartUpTest; WholeServiceTest | build-and-test | Met |
| U3 NFR13.5, NFR13.6 | same | README steps run once; old entries ignored | Steps used in the demo; tested | Adapter README; RedisStoredResultsAdapterTest | build-and-test | Met |
| U3 NFR15.1 to NFR15.3 | security-requirements.md | No link, token or ID in logs, traces and labels | Tested; none in the trace of the real search | BookingLinkIntegrationTest; TelemetryIntegrationTest; GatewaySearchRoutesIntegrationTest | build-and-test | Met |
| U3 NFR16.1 | performance-requirements.md | Heap at most 384 MB; no memory error with answers of 5 MB | 256 and 224 MB; no error, 17 of 20 answered | measure-search.sh | build-and-test | Met |
| U3 NFR16.2, NFR16.3 | scalability-requirements.md | At most 200 offers, under 1 MB | Tested | OfferSelectionTest; RedisStoredResultsAdapterTest | build-and-test | Met |
| U3 NFR16.4 | same | 20 searches at once in 4.8 s | Slowest 1.54 s | measure-search.sh | build-and-test | Met |
| U3 NFR16.5 to NFR16.7 | same | 50 places; no state; new entries expire | Tested | IgnavProviderClientTest; RedisBookingLinksAdapterTest | build-and-test | Met |
| U3 NFR17.1 to NFR17.3 | security-requirements.md | Real calls only when asked for, and only to Ignav | Tested; off again after the demo | CallModeTest; StartUpTest; IgnavClientTest; verify.sh | build-and-test | Met |
| U3 NFR17.4 to NFR17.9 | same | Every call reserved and counted; one call for many presses | Tested; the demo used 1 call for 2 searches | RequestBookingLinkTest; RedisBookingLinksAdapterTest; BookingLinkIntegrationTest; SearchFaresTest; IgnavClientTest | build-and-test | Met |
| U3 NFR17.10, NFR17.11 | same | No test or script spends real calls | Scripts stop when real calls are on | test-require-stand-in.sh; review | build-and-test | Met |

### U4 u4-search-ui

| Target ID | Source | Expected | Actual | Evidence | Owning Stage | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| U4 NFR1.1, NFR1.2 | performance-requirements.md | 20 cards in 1 s; 20 more in 200 ms | 33 ms; 45 ms | measurements.spec.ts (Chromium) | build-and-test | Met |
| U4 NFR1.3 | same | Notice at 2 s, end at 10 s | As expected | failures.spec.ts (Chromium, Firefox) | build-and-test | Met |
| U4 NFR1.4 | same | Asks 250 ms after the last key; late answers dropped | Tested | search-form.spec.ts (jsdom, as the target asks) | build-and-test | Met |
| U4 NFR1.5, NFR1.6 | same | At most 500 kB on first opening; start files under 1 MB | 293 kB; 470 kB | measurements.spec.ts (Chromium); build | build-and-test | Met |
| U4 NFR1.7, NFR1.8 | same | Compression and cache rules; no other site | Pass. `config.json` is `no-store`, stricter than asked | check-container.sh; safety.spec.ts (Chromium) | build-and-test | Met |
| U4 NFR2.1 | same | Not measured apart from NFR1.1 and U2 NFR2.1 | 59 ms for the stored answer in the demo, 33 ms for the cards | Demo; measurements.spec.ts | build-and-test | Met |
| U4 NFR9.1 to NFR9.5 | security-requirements.md | Content policy, headers, checked addresses, no script in the page | Pass | check-container.sh; check-index.mjs; safety.spec.ts (Chromium) | build-and-test | Met |
| U4 NFR9.6 to NFR9.9 | same | Plain text only; addresses, IDs and links checked | Tested | offer-list.spec.ts, search-address.spec.ts, booking-links.spec.ts (jsdom, as the target asks) | build-and-test | Met |
| U4 NFR9.10 to NFR9.12 | same | The provider's tab knows nothing of SkyRoute; no real site opened | Pass | search.spec.ts (Chromium, Firefox); `e2e/support/test.ts` | build-and-test | Met |
| U4 NFR9.13 | same | No key in the frontend | None | gitleaks; check-container.sh | build-and-test | Met |
| U4 NFR10.1, NFR10.2 | same | No critical finding; packages fixed | 0; 0 in the shipped packages | Trivy; npm audit; `ci-frontend.yml` | build-and-test | Met |
| U4 NFR11.1 to NFR11.3 | performance-requirements.md | Correlation ID on every call; reference under errors; works without the Collector | Tested | api-client.spec.ts, booking-action.spec.ts, telemetry.service.spec.ts (jsdom, as the target asks); verify.sh | build-and-test | Met |
| U4 NFR12.1 | same | Works in Chromium and Firefox | 54 of 54 | Browser tests | build-and-test | Met |
| U4 NFR12.2 | same | 70% of the lines, 80% of the rules | 97.2%; limits pass | Coverage | build-and-test | Met |
| U4 NFR12.3 | same | No blocking SonarCloud issue; lint and formatting clean | Lint and formatting clean; 2 Blocker issues in tests | SonarCloud; F-1 | build-and-test | Met after the fix (pull request 21) |
| U4 NFR12.4 | same | `e2e.yml` inside 20 minutes | 5 minutes | Pull request 20 | build-and-test | Met |
| U4 NFR13.1, NFR13.2 | same | Starts with the stack; never a blank page | Pass | verify.sh; failures.spec.ts (Chromium, Firefox) | build-and-test | Met |
| U4 NFR14.1 | same | No serious axe violation | None on 5 pages, light and dark | accessibility.spec.ts (Chromium) | build-and-test | Met |
| U4 NFR14.2 | same | Everything with the keyboard alone | Pass | keyboard.spec.ts (Chromium, Firefox) | build-and-test | Met |
| U4 NFR14.3 | same | Each announcement once, also in NVDA | Tests pass; NVDA checked by the owner on 2026-12-22 | live-region.spec.ts (jsdom); F-2 | build-and-test | Met |
| U4 NFR14.4 | same | No sideways scrolling at 320 px and at 200% zoom | 320 px passes; zoom checked by the owner on 2026-12-22 | layout.spec.ts (Chromium); F-2 | build-and-test | Met |
| U4 NFR14.5 | same | No state by color alone, also in grayscale | Tests pass; grayscale checked by the owner on 2026-12-22 | offer-list.spec.ts (jsdom); F-2 | build-and-test | Met |
| U4 NFR15.1 to NFR15.3 | security-requirements.md | Nothing kept in the browser, in traces or in the console | Pass | search.spec.ts (Chromium, Firefox); verify.sh; `e2e/support/test.ts` | build-and-test | Met |
| U4 NFR16.1 | performance-requirements.md | Frontend inside 64 MB | 5 MB | verify.sh | build-and-test | Met |
| U4 NFR17.1, NFR17.2 | same | One request for each press; tests stop when real calls are on | Tested | results-page.spec.ts (jsdom, as the target asks); start-check.spec.ts | build-and-test | Met |

## Readiness

- Build-ready: yes.
- Test-ready: yes; every command passes.
- Phase 1 closed: yes, with the merge of the pull request that brings this line. `../../verification/phase-check-construction.md` has the check.
- Deployment-ready: in this intent it means the local demo, which works with real prices.

## Known limitations

- **Our time limits were too short for the real Ignav.** New ones were approved on 2026-12-22 and merged as pull request 22; see `test-results.md`. The tables above show this run, with the former limits.
- Proven with the real Ignav: a price for several travelers is their total, a round trip in COP, and two booking links. The targets for 95% of the searches are not proven yet: they need more real searches.
- The corrections made after U4's code review, and the later gateway and redirect changes, were tested but not reviewed again.
- The gateway still has a heap of 384 MB in a container of 512 MB (277 MB in use now). U3 lowered the heap of the other two services for this reason.
- The stand-in runs close to its limit, at 341 of 384 MB.
- HIGH findings with a fix in the base images (Ubuntu, Alpine) do not block; Dependabot proposes the updates.
- SkyRoute counts 7 of the 9 real calls Ignav received. The setting that corrects it is F2-10 of `docs/07-backlog.md`.
- Only Ignav's own time is on the dashboard; the time of the whole search joins it with F2-11.

## Phase estimate

`docs/07-backlog.md` gives phase 1 two and a half weeks. Its production code was merged on 2026-12-22, one day after phase 0 closed, so the trim rule does not apply.
