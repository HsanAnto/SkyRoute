# Phase 0 - OpenTelemetry tracing from the browser to Jaeger

## What it is

A *trace* is the tree of *spans* (timed operations) caused by one request. W3C Trace Context carries the trace across processes in the `traceparent` header. OpenTelemetry (OTel) is the standard API and wire format (OTLP) for spans. The OTel Collector receives spans, batches them and forwards them; Jaeger stores and shows them.

## Why SkyRoute uses it

The skeleton must prove that one search can be followed from the browser through `api-gateway`, `search-service` and `provider-ignav` (US1.3, AC1.3.2). The same pipeline serves every later phase, and maps to CloudWatch and X-Ray in phase 5.

## How it is implemented here

- Java services: Micrometer Observation with the OpenTelemetry bridge (Spring Boot's OpenTelemetry starter). The sampler is always-on in the `local` profile; spans are exported over OTLP HTTP to `http://otel-collector:4318/v1/traces` with a 2 s export timeout, so a missing Collector never blocks a request (NFR11.3). Each service adds the `correlation.id` attribute to its spans; `search-service` records the call to the adapter as its own observation and marks it as an error when the hop fails.
- Browser: the OTel web SDK with the fetch instrumentation. `traceparent` is added only to requests for the gateway origin. Spans are batched (queue of 512, oldest dropped) and exported to the Collector at `http://localhost:4318/v1/traces` (the `OTLP_TRACES_URL` of the frontend container). Export errors are swallowed and written only at debug level (BR2.6). URL query strings and bodies are not recorded.
- Collector: OTLP HTTP receiver with CORS for the frontend origin and a 1 MB body limit, a batch processor (1 s or 512 spans), and an OTLP exporter to Jaeger.
- Jaeger: all-in-one with in-memory storage limited to 10,000 traces.

## How it is tested

- Java: the gateway integration test checks that an invalid `traceparent` starts a new trace and still succeeds; the stub test checks the failed hop.
- Frontend: `TelemetryService` tests check the propagation allow-list and that an export failure never throws.
- End to end: `scripts/verify.sh` finds the trace in Jaeger by the `correlation.id` tag (every 2 s for at most 30 s) and checks spans from gateway, stub and adapter. The browser span is checked by hand at the skeleton checkpoint in phase 0 and by Playwright from phase 1.

## Spike

The spike checks, on a throwaway `spike/phase-0-opentelemetry` branch that is never merged:

1. The Spring Boot 4 property names for the OTLP endpoint, the export timeout and the sampler.
2. That the Collector's OTLP HTTP receiver answers a browser preflight from `http://localhost:4200` and refuses another origin.
3. That Jaeger's query API finds a trace by the `correlation.id` tag.
4. That the pinned Collector (0.167.0) accepts `infra/docker-compose/otel-collector/config.yaml` (exporter `otlp/jaeger`, extension `health_check`) and the pinned Jaeger (2.23.0) accepts `infra/docker-compose/jaeger/config.yaml` (memory store, `healthcheckv2`); neither file could be loaded without a Docker daemon.

### Outcome (run 2026-12-21)

Run against the phase 0 Compose stack.

1. Holds. Spring Boot 4 reads `management.opentelemetry.tracing.export.otlp.endpoint` (with `timeout` and `connect-timeout` beside it) and `management.tracing.sampling.probability`. Every `verify.sh` run found its trace, which matches sampling at 1.0 in the `local` profile.
2. Holds. An `OPTIONS /v1/traces` preflight from `Origin: http://localhost:4200` gets `204` with `Access-Control-Allow-Origin: http://localhost:4200`; the same preflight from `http://evil.example` gets `204` with no `Access-Control-Allow-*` headers, so the browser refuses it.
3. Holds, through a different API than planned. Jaeger 2.23 no longer serves the legacy `/api/traces` endpoint (it answers `404`); the trace is found with `GET /api/v3/traces?query.service_name=api-gateway&query.attributes={"correlation.id":"<id>"}` plus a start-time window, and the answer is OTLP JSON. `verify.sh` uses this API. The UI search by tag (`correlation.id=<id>`) works as before.
4. Holds. Collector 0.167.0 and Jaeger 2.23.0 start with the committed configuration files and stay healthy; Jaeger lists `frontend`, `api-gateway`, `search-service` and `provider-ignav`. A search made from the browser produces one trace whose root span comes from `@opentelemetry/instrumentation-fetch` in `frontend`, followed by the gateway, `search-service` and `provider-ignav` spans (8 spans in all).
