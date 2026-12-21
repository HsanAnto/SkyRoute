# ADR 0010 - Tracing from the browser through an OpenTelemetry Collector

**Status:** Accepted
**Date:** 2026-12-21

## Context
One request must be traceable end to end, from the browser to the last service, and findable by its correlation ID. OpenTelemetry is in the tech stack ([ADR 0005](0005-tech-stack.md)), with Jaeger locally and X-Ray on AWS. The question is where the trace starts and how spans reach the backend, on a 16 GB machine where Jaeger must keep bounded memory.

## Decision
- The browser starts the trace: the frontend uses the OpenTelemetry web SDK (fetch instrumentation), sends `traceparent` and `X-Correlation-Id` with each call, and exports its own span.
- Every span, from the browser and from the services, goes over OTLP (HTTP, port 4318) to an **OpenTelemetry Collector**, which forwards it to Jaeger. The Collector accepts browser spans only from the frontend origin, rejects bodies over 1 MB and is bound to `127.0.0.1`.
- Jaeger v2 keeps traces in memory, at most 10,000, with 100% sampling locally. Traces are searched with Jaeger's `/api/v3` API.
- The Collector, Jaeger, Prometheus and Grafana run in the `observability` Compose profile. A failed span export never affects the page.

## Consequences
- Positive: one trace shows the whole request, including the browser call, and the services do not depend on the tracing backend: moving to X-Ray on AWS changes only the Collector's exporter (AWS Distro for OpenTelemetry).
- Positive: CORS and size limits for the browser live in one place.
- Negative: one more container in the stack, and the browser bundle includes the OpenTelemetry web SDK.
- Security: the Collector's browser-facing receiver has no authentication; this is accepted for a local-only stack and revisited before any cloud deployment (phase 5).

## Alternatives rejected
- The browser exports straight to Jaeger's OTLP endpoint: no Collector, but the browser and every service would be tied to Jaeger, and CORS and limits would depend on Jaeger's own settings.
- The trace starts at the gateway: simpler frontend, but the browser's own time (network, rendering of the error) would be missing from the trace.
