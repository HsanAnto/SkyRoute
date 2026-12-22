## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T16:15:06Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | services/search-service/src/main/java/com/skyroute/search/adapters/out/http/IgnavProviderClient.java > `call`, `readLink`, `readSearch`, `failedCall` | A call that the adapter reports as answered can be given back. If the adapter answers `200` (or `502` with `realCall: true`) and the body then breaks off or is not finished within the time limit, `readNBytes` throws, `call` passes the exception to `classify`, and the result is `FAILED`. The reservation is then returned and one failed call is counted, although Ignav may already have charged it. `classify` never looks at the status that arrived; the adapter's own client does keep it (`IgnavClient.broken`). The security design table "Settling a link lookup" says a `200` that is "not readable at all" is kept. The link tests do not cover this case, and the search test `anAnswerWhoseBodyIsTooSlowStopsAtTheTimeLimit` asserts `FAILED` for a slow `200` that says `realCall: true`. This comes from reading the code; it was not reproduced. It is unlikely on the internal network with small link answers. | Keep the reservation (`UNCERTAIN`) when a success status, or a `502` that may carry `realCall`, has arrived and the body cannot be read to its end, by remembering the status as `IgnavClient` does. Add tests for a link and a search answer that is cut or too slow after the status, or record in the security design that these are deliberately given back. | New |
| R-02 | Minor | infra/docker-compose/docker-compose.yml > service `ignav-wiremock`, `mem_limit` | The stand-in has little memory to spare. After `verify.sh`, `docker stats` showed 367.6 MiB of 384 MiB (95.7%), with `MaxRAMPercentage=75`. The code summary already reports one run in which it answered `500` to 2 of 20 large answers. This can make the measurement fail or the container restart. | Lower the Java share for the stand-in or raise its limit (the stack total leaves room), and measure again; or accept it and note it in the Compose README. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| `provider-ignav` `mvnw test` | 354 run, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS | Matches the summary's 354 of 354 |
| `search-service` `mvnw test` (the named subset) | 330 run, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS | The subset passes. The full count of 517 and the coverage figures were not run again |
| `api-gateway` `mvnw test -Dtest='Gateway*Test,OpenApiContractTest'` | 42 run, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS | The subset passes. The full count of 61 was not run again |
| `scripts/test-require-stand-in.sh` | 16 of 16 cases pass | Matches the summary |
| `scripts/verify.sh` | All 26 checks pass; the adapter counted 1 simulated call and no real one; limits 3700 < 4000, 3200 < 3500, 4000 + 800 < 5000, 3500 + 1000 < 5000 | Matches the summary |
| Jaeger traces and service logs of the last 20 minutes, searched for stand-in tokens and `example.com` links | No match; Redis spans carry only the command name | No leak of token or link seen in this run |
| Coverage floors, `measure-search.sh`, memory figures with a full heap | Not run | The summary's figures for these are unverified |

### Summary

No way was found to make a real call without a reservation, by default, from a test or a script, or twice for concurrent presses; the two Lua scripts, the claim lifetime and the time budgets fit together, and no key, token or link leak was seen. The one point to weigh is that `search-service` gives a reservation back when a successful adapter answer breaks off while it is being read.

**Limits of this review:** `infra/docker-compose/.env.example` was not read, because the session's rules refused the command that included it. The changes under `docs/learning/`, the frontend beyond its one comment, and most test files were not read line by line.
