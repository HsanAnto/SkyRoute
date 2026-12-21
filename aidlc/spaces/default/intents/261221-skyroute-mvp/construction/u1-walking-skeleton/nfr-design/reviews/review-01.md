## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-21T14:37:28Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/nfr-design/performance-design.md > Latency budget for one stub search | The claim that an inner timeout always fires before the outer one does not hold. The stub-to-adapter client has a 1 s connect timeout plus a 3 s read timeout, so its worst case is 4 s, which equals the gateway's 4 s route timeout and gives a race. The adapter-to-WireMock timeout is 2 s, so a WireMock delay above 3 s (the NFR16.2 test in performance-requirements.md) is cut off by the adapter at 2 s. The stub's 3 s timeout is then never exercised, and "slower than 3 s" in NFR13.5 effectively means slower than 2 s. | Make the stub-to-adapter budget a single overall 3 s deadline, or set connect plus read below 4 s with a margin. Say which timeout the NFR16.2 test exercises. Either test the stub timeout by delaying the adapter itself, or restate the budget as the 2 s adapter timeout plus the stub timeout. | New |
| R-02 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/nfr-design/reliability-design.md > Failure handling per hop (and logical-components.md, api-gateway row) | The gateway is said to answer a 503 Problem with the correlation ID on route timeout or connection error (NFR13.6). No mechanism is designed for it. Spring Cloud Gateway's default response timeout gives 504 and its default error body is not Problem Details. Nothing says how the correlation ID and the CORS headers are put on these error responses, and S0 can read the response only if CORS headers are present. | Design a gateway error handler: map timeout and connect failure to 503 `application/problem+json`, add `X-Correlation-Id` and the CORS headers, and run the correlation filter ahead of error handling. Add a gateway test for the stopped-stub case that checks the CORS headers. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/nfr-design/security-design.md > Network exposure | The design publishes the Prometheus UI, Grafana UI and Keycloak console on 127.0.0.1. security-requirements.md says only the gateway, frontend, Jaeger UI and Collector endpoint are published. The two files disagree. | Reconcile them by updating the requirement or recording the extra ports as an accepted extension. | New |
| R-04 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/nfr-design/observability-design.md > Tracing architecture | The text says "traceparent with the correlation ID", but `traceparent` carries the trace ID, not the correlation ID. The design does not say who generates the correlation ID when the browser has no answer (reliability-design.md says "the ID the browser generated"), nor that the browser must send a lowercase UUID and that the fetch instrumentation is allowed to propagate headers to the gateway origin. | State that the browser generates a lowercase v4 UUID, sends it as `X-Correlation-Id` and `traceparent` separately, and set the instrumentation's header-propagation allow-list for the gateway origin. | New |
| R-05 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/nfr-design/observability-design.md > NFR11.6 | Jaeger is capped at 10,000 traces and 512 MB, but no runtime memory ceiling is set (for example GOMEMLIMIT or Jaeger's max-traces setting for the chosen Jaeger major version). Go memory can pass the container limit, and an OOM restart loses all in-memory traces. Keycloak at 768 MB is also tight for a 180 s start target (NFR13.1). | Name the exact Jaeger setting and a soft memory limit below 512 MB. Note the Keycloak limit as something to confirm in the first start run. | New |
| R-06 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/nfr-design/security-design.md > Correlation ID handling | The design lowercases a valid UUID, while BR2.2 ("keeps only a well-formed UUID") and C8 ("echoed") do not mention normalization. The design notes the need for a documentation update, but the shared contract (C8) is not recorded as needing a change. | Add C8 to the documentation update list so downstream units do not assume the value is echoed unchanged. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| sensor-traceability --stage nfr-design | pass: true; no gaps, orphans, invalid entries or findings | Every NFR maps to a design. The Major findings are about design depth, not traceability. |

Checks done by hand: the memory table sums to 5,504 MB (core 2,240, apps 1,856, observability 1,408), matching the logical-components.md figure and under the 8,192 MB rule. The tech choices all stay inside the affirmed Tech Stack. The Collector CORS and 1 MB cap match NFR9.4 to NFR9.8.

### Summary

The six files are consistent, the memory arithmetic is correct, and the traceability tool passes. Two Major gaps remain: the nested timeout budget does not hold as written, and the gateway's Problem answer on timeout has no designed mechanism. Neither blocks implementation, so the verdict is READY with two Major findings that should be fixed before Code Generation.
