## Review

**Verdict:** NOT-READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-28T14:58:35Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Critical | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u7-multi-provider-search/nfr-requirements/scalability-requirements.md > NFR16.1 and NFR16.2 | The memory targets rest on a heap that `search-service` does not have. NFR16.1 and the confirmed summary say 384 MB, but `services/search-service/Dockerfile` starts it with `-Xmx224m` in a 512 MB container and states that the JVM uses up to about 240 MB outside the heap (`infra/docker-compose/README.md` also says heap 224 MB). If the cap stays at 224 MB, "at most 384 MB" can never fail, and 120 MB of raw answers (20 searches x 3 sites x 2 MB) is over half the heap before they are turned into objects: `IgnavProviderClient.readSearch` holds the whole body as bytes and builds a full JSON tree with `readTree`, usually several times the text size, and `-XX:+ExitOnOutOfMemoryError` then stops the service. If the cap is raised to 384 MB, 384 + 240 = 624 MB does not fit in the 512 MB container. Nothing tests the worst case: the load test of NFR16.1 uses 50 offers from each site. | State the real heap cap and container limit of `search-service` with three sites, with the arithmetic (heap plus memory outside the heap within the container, sum of containers under 8 GB), and tell the owner that the confirmed "384 MB" differs from today's 224 MB. Derive the answer size limit from that heap, counting the parsed form and not only the raw bytes. Add a requirement that runs 20 searches at once with all three sites answering at the size limit, with no out-of-memory error and no restart. | New |
| R-02 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u7-multi-provider-search/nfr-requirements/performance-requirements.md > NFR1.7 | The target "the service's own work (its time minus the slowest site's part) p95 under 200 ms" cannot be measured as written. k6 calls the gateway, so it has no per-search time of `search-service`; the answer carries only each provider's latency, and the kept results hold "times, statuses and correlation IDs only" (NFR15.3). A Prometheus histogram of the service cannot be reduced request by request by the slowest site's part. | Say what is measured and where its two numbers come from for the same search. For example: the k6 total at the gateway minus the largest provider latency in the answer, with the gateway and network time counted inside the 200 ms and the latency kept with the results; or a metric in `search-service` for its own work. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u7-multi-provider-search/nfr-requirements/reliability-requirements.md > NFR4.2 | The 200 ms wait before a retry is in the confirmed summary but not in the functional design: BR1.4 and WF2 step 6 have no wait, and the state text and assumptions still say the retry has 10.3 s (Ignav) and 2 s (others). With the wait, a SerpApi call failing just before 2 s leaves about 1.8 s, less than the 2 s upper end of its simulated 1 to 2 s. A developer following BR1.4 would leave the wait out. | Add the wait to BR1.4, WF2 and the retry-window assumption, with the corrected time left, or note in NFR4.2 that it supersedes them. | New |
| R-04 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u7-multi-provider-search/nfr-requirements/security-requirements.md > NFR9.3 | Encoding the ID as one path part does not stop `.` or `..`: dots are not encoded, and `ProviderOffer.isValidId` accepts any 1 to 256 printable characters, so a crafted offer ID of `..` can be normalised to another address of the adapter. The test lists `..` but gives no expected result, and no answer is stated for IDs that are refused. | Require that `.` and `..` (and any ID the adapter server would not accept as one path part) are answered as not found without a call, and that the test checks the path the stand-in receives, or that it receives nothing. | New |
| R-05 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u7-multi-provider-search/nfr-requirements/observability-requirements.md > Indicators, "Allowance used" | The objective "Never over 100%" of calls used against the cut-off contradicts the functional design: calls already used may be over the cut-off (BR6.2 and the edge case "the service starts, warns and skips Ignav"), and the setting is added to the calls used (NFR11.7). | Restate the objective as "no new real call once calls used have reached the cut-off". | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| `aidlc engine sensor-traceability --stage nfr-requirements` | pass: true, findings_count 0, no gaps or orphans | Every inception NFR is mapped or marked not applicable. It does not check whether targets can be met or measured. |

### Summary

The `search-service` memory targets contradict the running 224 MB heap and 512 MB container, so the three-site memory budget has to be worked out again. One speed target also has no way to be measured; the other points are small.
