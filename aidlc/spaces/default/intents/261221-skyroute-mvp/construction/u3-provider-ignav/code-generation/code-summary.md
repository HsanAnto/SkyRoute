# Code Summary - u3-provider-ignav

Plan: `code-generation-plan.md` (approved; all 20 steps done). Test instructions: `unit-test-instructions.md`.

**Pending: the demo with a real key (WF5).** No key was available, so nothing here was tried against the real Ignav. No real call was made, and real calls are off by default.

## Spikes (run before any production code)

| Spike | Outcome | Contradicts the design |
| --- | --- | --- |
| Ignav response mapping | Published answers map to C2 without a guess and prices stay exact. 20 answers of 5.2 MB are read one itinerary at a time with a 128 MB heap; reading them whole runs out of memory | No |
| Stubs from a specification | One set of files serves Compose and the tests and is checked against Ignav's specification. The stand-in needs 384 MB to serve 20 answers of 5 MB | No; the infrastructure design allowed the increase |
| One call for presses at the same time | 50 presses over two instances make one call, in 5 of 5 rounds; without the script they made 32 to 50. When the holder dies, the others stop waiting and a late holder changes nothing | No |

Notes: `docs/learning/phase-1-ignav-mapping.md`, `phase-1-wiremock-from-a-specification.md`, `phase-1-one-call-for-many-requests.md`. The spike code was removed.

## Files created, changed and removed

| Area | Paths |
| --- | --- |
| Contracts | `contracts/openapi/provider-internal.yaml`, `contracts/openapi/public-search.yaml`, `contracts/README.md` |
| Adapter | `providers/provider-ignav/src/`: call mode and key, mapping, limit of 200, link choice and check, `SearchFares`, `FindBookingLink`, client for Ignav, two controllers, telemetry, settings; `pom.xml`, `Dockerfile`, README. The stub classes and their tests are removed |
| search-service | `services/search-service/src/`: `RequestBookingLink`, `PressOutcome`, links and claims in Redis with two Lua scripts, second operation of the adapter client, new operation in `OfferController`, new format of stored searches, telemetry; `Dockerfile`, README |
| api-gateway | Time limit of the `search-service` route as a setting, its check at start, README |
| Local stack | `infra/docker-compose/docker-compose.yml`, `.env.example` (names only), README, the stand-in's answers in `wiremock/ignav/` |
| Scripts and CI | `scripts/require-stand-in.sh`, `scripts/test-require-stand-in.sh`, `scripts/verify.sh`, `scripts/measure-search.sh`, `ci-provider-ignav.yml`, `e2e.yml` |
| Documentation | `docs/02` to `docs/05`, `docs/08`, ADR 0007, three learning notes |
| Frontend | One comment about the time limit in `core/api-client.ts` |

`source-manifest.json` lists the 203 paths.

## Key implementation decisions

- Real mode exists only with the switch exactly `true` and a valid key. Its address is fixed in the code, and the stand-in mode has no field for a key.
- A press takes the claim, a call place and a reservation, in this order, then calls, and then settles and ends the claim together. The claim is ended whatever happens.
- Any success status of Ignav counts as charged, also when its content cannot be read.
- An answer of the adapter that starts with success and then breaks off, is too slow or is too large stays counted, for searches too. The review found that it was given back.
- An unexpected error during a press keeps its reservation counted, on the safe side.
- Stored searches and links end at one absolute time, so a link never outlives its search.
- Only four Ignav error codes are known by name; any other is `unknown`.

## Test results

| Component | Tests | Line coverage | Floors |
| --- | --- | --- | --- |
| provider-ignav | 354 of 354 pass | 97.1% overall, 99.0% domain | 70% / 80% met |
| search-service | 521 of 521 pass | 96.9% overall, 97.2% domain | 70% / 80% met |
| api-gateway | 61 of 61 pass | 95.9% overall, 95.2% domain | 70% / 80% met |

The counts include each case of a parameterized test. `scripts/test-require-stand-in.sh`: 16 of 16 cases pass. `scripts/verify.sh`: all 26 checks pass.

| `scripts/measure-search.sh`, slowest result of the last runs | Result | Target |
| --- | --- | --- |
| Cached search, p95 | 7 ms | 300 ms |
| Airports, p95 | 5 ms | 200 ms |
| Offer details, p95 | 5 ms | 200 ms |
| Known booking link, p95 | 6 ms | 200 ms |
| 20 searches at once, slowest | 1.80 s | 4.8 s |
| Cached search with 200 offers, p95 | 12 ms | 300 ms |
| Offer details with 200 offers, p95 | 9 ms | 200 ms |
| Adapter's own work with 200 offers, p95 | at most 89 ms | 100 ms |
| 20 answers of 5 MB at once | 18 to 20 answered, no memory error | at least 15, no memory error |

Test first: the Red runs of Steps 4 to 7, 11 and 12 were recorded. All of them were compilation failures (the class did not exist yet), not failed assertions.

## Memory of the two services

After repeated answers of 5 MB, the adapter held about 510 of its 512 MB, and `search-service` reached about 670 MB, part of it in swap. It is not a leak: the data in use stays the same (27 MB in `search-service`), but Java lets the heap grow to its limit and needs more memory outside it. With a heap of 384 MB both did not fit in 512 MB.

The heap is now 256 MB in the adapter and 224 MB in `search-service`. With the whole heap taken from the start, which is the worst case, they stay at 437 and 465 MB, and every measurement above is still met. The requirement (NFR16.1) says at most 384 MB.

## Open points

1. **The real demo is pending** (WF5): it needs the owner, a key and a few calls of the allowance. How large real answers are, and whether real values differ from the published specification, is known only then.
2. **`api-gateway` still has a heap of 384 MB in 512 MB**, so the same can happen there after long use. It was at about 317 MB. This Unit does not cover its memory.
3. In one run the stand-in answered `500` to 2 of 20 answers of 5 MB, probably for lack of memory. The adapter handled both correctly.
4. Failed simulated calls count toward the 30 failed calls a day, as designed, so those two are in today's counter.
5. `docs/06` still says that each service has a heap cap of 384 MB. It is correct as an upper limit, and the plan does not include that file.

## Not run here

- The GitHub workflows, SonarCloud, Trivy and gitleaks: they run in CI only. Both changed workflow files are valid YAML.
- Anything against the real Ignav.

## Deviations from the plan

1. The stand-in has 384 MB instead of 256 MB and keeps at most 1 KB of each answer for its log. The stack total is 4,864 MB.
2. The heap of both services is lower, as explained above. The two `Dockerfile` files were not in the plan.
3. The gateway does not start when `SEARCH_SERVICE_TIMEOUT_MS` is not a number over 1000. Otherwise a wrong value would show only when someone searches.
4. The adapter no longer pushes metrics to the Collector, as in `search-service`: Prometheus reads them, and the push failed.
5. The quota adapter in `search-service` uses the same small class to load its scripts as the new links adapter. Its behavior and tests did not change.
6. A few helper types were added (`LinkLookup`, `ClaimState`, `LinkMetricsPort`, `StoredSearchFormat`, `RedisScript`, `ProviderPausedException`). They store nothing new.
7. In U2 a search answer that was too large or too slow to finish was given back. It now stays counted, as ADR 0007 says for an unknown outcome.
8. The old time limits were also corrected in the mockups, the Unit list and the delivery plan, because U4 and U7 read them.
