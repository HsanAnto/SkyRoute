# Phase 1 - Time limiter around a provider call

## What it is

An HTTP client has separate limits for connecting and for waiting. A Resilience4j `TimeLimiter` adds one limit for the whole call: it runs the call as a future, waits for it at most a fixed time, and cancels it when the time is over.

A *virtual thread* is a thread managed by the JVM that costs almost nothing while it waits, so each provider call can have its own.

## Why SkyRoute uses it

A search waits at most 3 s for a provider (BR3.1). A provider can connect quickly, answer the headers and then send the body very slowly. The HTTP client's limits do not cover that in every case, so the total needs a limit of its own. In phase 2 the retry and the circuit breaker join the time limiter in the same class.

## How it is implemented here

- The client of the site (`IgnavProviderClient` in phase 1, `ProviderClient` for every site since phase 2) runs the call on a virtual thread and waits for it through a `TimeLimiter` of 3 s with `cancelRunningFuture(true)`. Cancelling interrupts the thread, which closes the HTTP connection.
- The HTTP client keeps its own limits (1 s to connect, 3 s to read) as a second guard.
- The virtual thread does not inherit the log context or the trace. The executor is wrapped with Micrometer's `ContextExecutorService`, which copies every registered thread-local value. `correlationId` needs its own `ThreadLocalAccessor`; the trace has one already.
- A Resilience4j `Bulkhead` allows 50 calls at once. A place is taken before the quota reservation, without waiting.

## How it is tested

`ProviderClientTest` with WireMock: a slow answer, a body sent in pieces over more than 3 s, a refused connection, an unknown host and a connect timeout. The tracing tests check the correlation ID on the adapter span.

## Spike

The spike asks whether the limiter stops at 3 s while connecting, waiting and reading the body, whether the thread is freed, whether the correlation ID and the trace survive the change of thread, and which release works with Spring Boot 4.

### Outcome (run 2026-12-21)

Spring Boot 4.2.1, Java 25, Resilience4j 2.4.0 (`resilience4j-timelimiter`, `resilience4j-bulkhead`), small socket servers as the provider, the client's own read limit raised to 30 s so that only the limiter could stop the call.

| Case | Caller returned after | Result | Thread afterwards |
| --- | --- | --- | --- |
| Server accepts and never answers | 3,023 ms | `TimeoutException` | Ended at the same moment; the server saw the connection close |
| Headers at once, then one byte every 300 ms | 3,001 ms | `TimeoutException` | Ended 3 ms later; connection closed |
| Address that never accepts, connect limit 30 s | 3,001 ms | `TimeoutException` | Ended 1 ms later |
| Same address, connect limit 1 s | 1,002 ms | `HttpConnectTimeoutException`, caused by a `ConnectException` | Ended |
| Normal answer | 3 ms | `ok` | Ended |

- In every case the MDC of the virtual thread had the correlation ID, the `traceparent` header belonged to the caller's trace, and both spans had the same trace ID and `correlation.id`.
- The Spring Cloud 2026.0.1 BOM already manages Resilience4j 2.4.0, so no version is written in the service's `pom.xml`. The core modules are enough; the Spring Boot starter is not needed.
- A connect timeout arrives as a kind of HTTP timeout. It must be recognized before the general timeout, because in that case the request was never sent.
