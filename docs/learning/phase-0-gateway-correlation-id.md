# Phase 0 - Gateway routing and the correlation ID

## What it is

Spring Cloud Gateway is a reactive (WebFlux and Netty) reverse proxy. A *route* matches a request (here by path) and forwards it to a URI. *Filters* change the request or response on the way.

The correlation ID is a UUID that names one user action. It travels in the `X-Correlation-Id` header through every hop, is written in every log line and span, and is echoed to the browser, which shows it on S0 (C8, FR16.1).

## Why SkyRoute uses it

The gateway is the single entry for the browser: it applies CORS, decides the correlation ID and hides internal endpoints (`/internal/**` has no route). The correlation ID lets the owner go from a screen to the trace in Jaeger and to every log line of the request.

## How it is implemented here

- Route `search-service`: `Path=/api/v1/**` to the search stub, with a 4 s response timeout and a 1 s connect timeout (total time, connect included: the inner budgets are 3 s and 2 s, the browser gives up at 10 s).
- `CorrelationIdWebFilter` runs first. It calls the domain value object `CorrelationId.fromHeader(value)`:
  - missing: new lowercase UUID v4;
  - well-formed UUID in any case: kept, normalized to lowercase;
  - anything else (wrong length, non-hex, control characters, longer than 36 characters): replaced. The rejected value is never logged, traced or echoed, and the length is checked before any other processing.
  The filter writes the kept value into the forwarded request, the response, the Reactor context (for log lines) and the server span (`correlation.id`).
- CORS comes from typed configuration: the frontend origin only, `GET`, `POST`, `OPTIONS`, headers `Content-Type`, `X-Correlation-Id`, `traceparent`, `tracestate`, exposed `X-Correlation-Id`, no credentials, preflight cached 10 minutes.
- `GatewayProblemHandler` turns routing failures into RFC 9457 Problem Details: a route timeout gives `504 /problems/upstream-timeout`, a connection failure gives `503 /problems/service-unavailable`. Both carry `correlationId`, the `X-Correlation-Id` header and the CORS headers.

## How it is tested

- `CorrelationIdTest` (domain, written first): the three input cases and the `toString` rule.
- `GatewayRoutingIntegrationTest` with WireMock standing in for the search stub: header forwarded and echoed, CORS allowed and refused, no `/internal` route, a 4.5 s WireMock delay gives 504, no listener gives 503, an invalid `traceparent` still succeeds.

## Spike

The spike checks, on a throwaway `spike/phase-0-gateway-correlation` branch that is never merged:

1. The Spring Cloud Gateway release train that matches Spring Boot 4 (`spring-cloud-starter-gateway-server-webflux`) routes `/api/v1/**` with per-route `response-timeout` and `connect-timeout` metadata.
2. A `WebFilter` with the highest precedence runs before the gateway's handler mapping, so its header change is what the route forwards.
3. The exception raised for a route timeout and for a refused connection, so the error handler can tell them apart.

Outcome: pending the owner's run. The gateway integration test exercises the same three points against WireMock; the owner records the spike outcome here before the skeleton checkpoint.
