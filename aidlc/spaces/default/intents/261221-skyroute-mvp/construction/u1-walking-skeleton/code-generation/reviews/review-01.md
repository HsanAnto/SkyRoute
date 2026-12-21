## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-21T18:37:56Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | scripts/verify.sh (whole script); aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u1-walking-skeleton/code-generation/code-summary.md > Tests written but not executed | The end-to-end check that proves the skeleton (Compose start, search through the stack, Jaeger trace by correlation ID, failure path, 5,504 MB limits) has never run, because Docker was not available. The Compose health checks, the Jaeger tag query (`correlation.id`) and the search-service 503 on a stopped adapter are therefore unproven. | Run `bash scripts/verify.sh` on a machine with Docker before the skeleton checkpoint, and record its output. Treat any failure as a defect in this Unit. | New |
| R-02 | Minor | scripts/verify.sh > happy path `offers=` line | The script uses `set -euo pipefail`. When the body has no `"offerId":"stub_` match, `grep -o` exits 1 inside the command substitution and the script stops there. The intended `fail "expected 200 with two stub offers ..."` message, which prints status and body, is never reached. | Make the count tolerant, for example `grep -o ... \|\| true` or `grep -c`, so the failure branch prints its diagnostics. | New |
| R-03 | Minor | services/api-gateway/src/main/resources/application.yml > spring.cloud.gateway.server.webflux.httpclient | The gateway sets `connect-timeout: 1000` and `response-timeout: 4s` as separate timers. Reactor Netty's response timeout starts after the connect, so a slow connect plus a slow answer can take up to about 5 s, not the designed total of 4 s. Browser 10 s still holds. The tests cover a slow response (about 4 s) and a refused connection, but not a slow connect. | Either enforce a single 4 s total (for example a per-route overall timeout or a `Mono.timeout`), or document that the gateway's 4 s counts from the end of the connect. Add a test for the chosen behaviour. | New |
| R-04 | Minor | services/api-gateway/src/main/resources/application.yml > routes search-service Path | The route is `Path=/api/v1/**`, wider than the `/api/v1/searches` that security-design.md describes (code-summary deviation 10). Any future search-service path under `/api/v1` becomes publicly reachable and unauthenticated by default. | Narrow the predicate to the paths the design lists, or amend security-design.md and get the checkpoint confirmation recorded. | New |
| R-05 | Minor | services/*/src/test/java/**/HexagonalArchitectureTest.java | The ArchUnit tests have two rules: domain depends only on `java..` and the domain package, and application does not depend on adapters or Spring. In api-gateway the application package is empty and the rule passes only through `allowEmptyShould(true)`. No rule stops `adapters.in` depending on `adapters.out`, or the domain and application depending on `config`. | Add rules for adapter-to-adapter and inward-to-config dependencies. State in the test that the gateway's application rule is intentionally empty in phase 0. | New |
| R-06 | Minor | infra/docker-compose/docker-compose.yml > provider-ignav, search-service, api-gateway (`apps` profile) | The services export traces to `otel-collector`, which is only in the `observability` profile. Running `--profile apps` alone gives OTLP export errors in every service log. The failure is non-fatal (the 2 s export timeouts are set). | Document in the README that `apps` without `observability` logs export errors, or make the exporter endpoint optional in that mode. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| aidlc engine sensor-traceability --stage code-generation | pass: true; gaps, orphans, invalid entries and invalid targets all empty; findings_count 0 | Every ID maps to a target that exists. |
| ./mvnw -B -q test in services/api-gateway | Ran to the end with no test failure or error in the output. Logs show the 503 path (`AnnotatedConnectException`) with the correlation ID. | Supports the 39 passing tests in the summary. Not independently run for search-service, provider-ignav or the frontend. |

Checked and found sound: the gateway `CorrelationId` keeps a well-formed UUID in lowercase and replaces anything else, checking length before the pattern, and the rejected input is never stored or logged. The filter echoes the ID on the response, including through `beforeCommit`. `GatewayProblemHandler` returns 504 `/problems/upstream-timeout` and 503 `/problems/service-unavailable` with the correlation ID and CORS headers. The nested timeouts are 2/3/4/10 s. The Compose limits sum to 5,504 MB, every published port is bound to 127.0.0.1, and the health checks and `depends_on` conditions are consistent. The CI workflows follow the changes and result job design. Money uses `BigDecimal` and no floating-point type appears in main code. I did not read `.env.example`, which is denied by the auto-mode rules, so the secrets check there was not done.

### Summary

The implementation follows the approved design closely: correlation ID handling, gateway error answers, nested timeouts, Compose limits and CI structure all check out, and the traceability sensor passes. The one Major finding is that `verify.sh` has never run, so the skeleton's end-to-end claim is unproven until the owner runs it before the checkpoint. The remaining findings are Minor.
