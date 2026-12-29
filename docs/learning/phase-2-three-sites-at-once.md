# Phase 2 - Three sites at once

## What it is

A *fan-out* sends one request to several services at the same time and waits for all the answers. It takes as long as the slowest one and not as long as the sum.

A *bulkhead* gives each service its own number of places, so that a slow one cannot use up those of the others. The name comes from the walls that divide the hull of a ship.

## Why SkyRoute uses it

Ignav needs 3 to 8 s, the other sites less than 4 s. One after the other they would pass the time limit of the page. The sites also fail apart from each other, and a failure of one must not change or delay the others.

## How it is implemented here

- The request thread starts one task for each active site on the executor of virtual threads and waits for all of them. It has no time limit of its own, because every step of a task has one.
- A task runs the whole part of its site and always returns a result. An unexpected error is caught at its edge and becomes `ERROR` for that site.
- The limit of a site is a fixed end time. Each call, the retry included, gets the time that is left until then. When it is over the call is cancelled, which closes its connection.
- Each site has 50 places, shared by its searches, links and live checks. They share one HTTP client, which is replaced after a call that ended early (see "A connection that stayed half open").
- `ContextExecutor` copies the correlation ID and the current span to the thread of each site, and again to the thread of each call.
- Java's structured concurrency would fit, but it is still a preview in Java 25, so it is not used.

## How it is tested

`ProviderClientTest` with WireMock covers every way a call can end. `WholeServiceTest` covers three sites of 1 s in under 2 s, one silent site, the longest path with a retry, and 20 searches at once. `TelemetryIntegrationTest` checks the correlation ID and the trace of a search with a retry.

## Spike

The spike asks whether time limits, cancelled calls, correlation ID and trace hold when three calls run together, 20 searches at a time, and whether every thread, place and connection is given back.

### Outcome (run 2026-12-28)

Spring Boot 4.2.1, Java 25, Resilience4j 2.4.0, the executor of `search-service`, three small socket servers as sites, limits of 12.3 s, 4 s and 4 s.

| Case, 20 searches at once | Time of a search | What each site gave |
| --- | --- | --- |
| Three sites of 1 s | 1,018 to 1,025 ms | 60 answers |
| Ignav never answers; SerpApi sends one byte every 300 ms; SkyRoute Air fails after 1.9 s and its retry never answers | 12,301 to 12,303 ms | Ignav stopped after 12,300 to 12,302 ms, SerpApi after 4,001 to 4,006 ms, SkyRoute Air after 4,001 to 4,010 ms with 2 calls |
| An unexpected error in one part, a retry that works in another | 322 to 330 ms | The other two answered |
| Three sites of 1 s again | 1,009 to 1,019 ms | 60 answers, so nothing was lost before |

- **Given back**: 5 ms after the slowest case no call was running, all 150 places were free, and the sites saw the connections of the stopped calls close. After good answers the 20 connections of each site stay open for the next search.
- **Trace**: in the 60 searches that were checked, one trace held the search, its three sites, every call and its HTTP request, and each request arrived with the correlation ID and the trace of its own search.
- **Shutdown**: closing the executor waited for the 20 calls that were running. All ended well.
- **Structured concurrency**: the compiler of Java 25 refuses it without `--enable-preview`.

One result changes the code. When the thread that waits is itself stopped, the time limiter does not cancel the call:

| A part is stopped after 0.5 s, its site never answers | The call ends |
| --- | --- |
| Time limiter as in phase 1 | 3,506 ms later, by the read limit of the HTTP client |
| Our code cancels the call when it is stopped | 5 ms later |

So the client cancels its call in both cases: when the time is over and when it is stopped.

### A connection that stayed half open (found by CI, 2026-12-28)

With one client for all calls of a site, the test of an answer that is too large failed now and then. Closing the answer early only shut down the sending side of the connection. The rest waited until the thread of Java's `HttpClient` woke up, and nothing wakes it: it sleeps up to 3 s. Until then the site was stuck in its write and the system kept up to 6 MB of unread data. The place of the call was already free, so the limit of 50 did not count this connection.

| An endless answer, closed after 2 MB | Closed over 2 s later | Longest |
| --- | --- | --- |
| One client for all calls, Linux | 14 of 240 | 3,005 ms |
| One client for all calls, Windows | 11 of 60 | 3,001 ms |

The first fix gave each call a client of its own and shut it down at the end. It closed every connection at once, but the next complete load test failed: `search-service` ran out of its 384 MB of heap and `provider-ignav` filled its container. There were two reasons:

- **A leak in `search-service`.** Every client stayed in memory. It happens only when the `RestClient` that is built for each call has a request interceptor, here the one for the correlation ID. What exactly holds the clients was not looked for.
- **Late cleaning in both.** A finished client lived long enough to reach the old part of the heap, where only a full collection removes it. In a test of `provider-ignav` with 256 MB the heap filled to 232 MB, against 37 MB with one client.

| Stays in `search-service` after full collections | For each call |
| --- | --- |
| One client for all calls | 0.5 KB |
| A client for each call | 37 KB; all 2,199 clients still there |
| `RenewableHttpClient` | 0.5 KB |
| `RenewableHttpClient`, every answer closed before its end | 0 KB; 2 clients left after 2,000 calls |

The second fix, `RenewableHttpClient`, keeps one client for all calls. Only when an answer was not read to its end does a new client take its place, and `shutdown()` on the old one wakes its thread and lets its other calls finish. Choosing the client and sending the request happen under one lock, so no request reaches a client that takes no new ones. In a Linux container the connection was closed within 2 s in 800 of 800 runs for each service, and 20 calls beside ten answers that were too large all ended well in 160 of 160 runs.

The lesson: a fix for one resource can use up another. The unit tests, `verify.sh` and 20 searches at once all passed with the first fix; only the long load test showed the memory.

`provider-ignav` made its client for Ignav in the same way and had the same fault with an answer over 5 MB: 3 of 20 connections were not closed within 2 s. It gets the same class in a change of its own.
