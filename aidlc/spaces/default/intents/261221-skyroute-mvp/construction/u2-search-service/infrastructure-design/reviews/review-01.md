## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T03:48:17Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u2-search-service/infrastructure-design/infrastructure-specification.md > Infrastructure Services, api-gateway row ("pool of 50; at most 500 ms waiting for a connection") | The pool of 50 and the 500 ms wait will not take effect as described. `services/api-gateway/src/main/resources/application.yml` sets only `httpclient.pool.max-connections: 10` and no pool type. In the gateway version in use (spring-cloud-gateway-server-webflux 5.1.1) the default type is `ELASTIC`, which ignores `max-connections` and the acquire timeout and allows unlimited connections; only `FIXED` reads them. A developer who raises 10 to 50 and adds a timeout gets no limit and no `503`. The quality design's "up from 10" rests on the same wrong assumption. | State the gateway settings: `spring.cloud.gateway.server.webflux.httpclient.pool.type: fixed`, `max-connections: 50`, `acquire-timeout: 500`, and a gateway test that fills the pool and expects `503`. Note that the pool-wait exception is a kind of `TimeoutException`, so `GatewayProblemHandler` must match it before the general timeout case, which answers `504`. Correct "up from 10" in performance-design.md and scalability-requirements NFR16.3 wording if it is kept. | New |
| R-02 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u2-search-service/infrastructure-design/cicd-pipeline.md > Deployment, promotion and rollback (and infrastructure-specification.md > Undoing the change) | The rollback does not roll back. `docker compose up -d` without a profile starts only PostgreSQL, Redis, Keycloak and Mailpit; `search-service` and `api-gateway` are in the `apps` profile. Also, both are tagged `skyroute/...:local`, so `up` without `--build` reuses the image built from the reverted code. After following the step, the change being rolled back is still running (the command also needs the Compose file path or folder). | Write the full command, for example `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d --build`, and use it in both documents. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u2-search-service/infrastructure-design/cicd-pipeline.md > Changes, `scripts/measure-search.sh` row (and traceability.json > NFR16.3) | NFR16.3 asks for 20 different searches at once with the provider stub answering after 1.5 s, each within 3.8 s. The design says only "20 searches at once". The WireMock mapping has no delay, is mounted read-only and its port is not published, so the script has no stated way to add one. Identical searches would be answered from the cache and prove nothing. | Say that the 20 searches differ (none stored) and how the 1.5 s delay is set and removed, for example a delayed mapping for a dedicated route or date, or an admin call through `docker compose exec`. | New |
| R-04 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u2-search-service/infrastructure-design/cicd-pipeline.md > End-to-end check | NFR16.2 is verified by "stack check reads the configured maximum" (and a Testcontainers test). None of the nine `verify.sh` steps reads Redis `maxmemory`, while traceability.json marks NFR16.2 OK. | Add a step that reads `CONFIG GET maxmemory` (and the policy) from the running Redis and fails unless it is 80 MB and `volatile-ttl`. | New |
| R-05 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u2-search-service/infrastructure-design/cicd-pipeline.md > End-to-end check, step 7 | The search after the Redis restart does not say which date it uses. With the date of step 4 the result is still stored (it survives in the append-only file), so the step only proves a read and never exercises reserve, adapter call, settle and store after the restart. A date shared with step 8 would also turn the expected `503` into a stored `200`. | State that step 7 searches a date of its own, different from steps 4 and 8, and expects `fromCache` false. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| `aidlc engine sensor-traceability --stage infrastructure-design` | `{"pass":true,"gaps":[],"orphans":[],"missing_from_table":[],"missing_from_upstream_ids":[],"invalid_entries":[],"invalid_targets":[],"findings_count":0}` | Every requirement ID has a row. The tool does not check that a target really meets the requirement; see the NFR16.2 and NFR16.3 findings. |
| `javap` on spring-cloud-gateway-server-webflux 5.1.1 (`HttpClientProperties$Pool`, `HttpClientFactory.buildConnectionProvider`) | Default pool type `ELASTIC`; `maxConnections` and `acquireTimeout` are read only for `FIXED` | Evidence for the gateway pool finding. |

No unit tests were run: this is a design review and no code of this design exists yet.

### Summary

The Compose, CI and monitoring changes fit the real files and the quality design, with no Critical flaw. Before code generation, fix two concrete errors: the gateway pool limit does not work without a fixed pool type, and the written rollback command leaves the reverted services running.
