# Business Rules - u1-walking-skeleton

Inputs: `inception/user-stories/stories.md` (US1.1 to US1.4), `inception/requirements-analysis/requirements.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `functional-design-questions.md` Q1 to Q3, team practices.

```yaml
rules:
  # Group 1 - stack and service template
  - id: BR1.1
    statement: The core infrastructure (relational database, cache, identity server, cloud emulator, mail catcher) starts with one command and reports healthy within 3 minutes from a clean checkout
    category: constraint
    applies_to: local stack
    trigger: stack start
    logic: IF the stack starts without profiles THEN all five core containers report healthy within 180 s
    violation: the start is reported failed, naming the container that is not healthy
    source: FR1.1, NFR13
  - id: BR1.2
    statement: Prometheus, Grafana, Jaeger and the OpenTelemetry Collector run only when the observability profile is enabled
    category: policy
    applies_to: local stack
    trigger: stack start
    logic: IF the observability profile is off THEN none of the four runs; IF on THEN all four start and report healthy
    violation: not applicable (configuration rule checked by a stack test)
    source: FR1.1, NFR16
  - id: BR1.3
    statement: No backend service container uses more than 384 MB of heap
    category: constraint
    applies_to: every backend service
    trigger: service start
    logic: IF a service starts THEN its maximum heap is capped at 384 MB
    violation: the stack test fails and names the service
    source: NFR16
  - id: BR1.4
    statement: Every service folder has a README that says how to start, configure and test the service
    category: policy
    applies_to: every service and the frontend
    trigger: pull request
    logic: IF a service folder has no README with the three sections THEN the definition of done is not met
    violation: the pull request checklist is not complete
    source: FR1.1
  - id: BR1.5
    statement: The domain layer depends on neither the framework nor the adapters layer
    category: constraint
    applies_to: every backend service
    trigger: build
    logic: IF any domain type refers to a framework type or an adapters type THEN the architecture test fails
    violation: the build and the pull request fail
    source: FR1.2
  - id: BR1.6
    statement: Every running service answers its health check with UP and writes its logs as one JSON object per line
    category: constraint
    applies_to: every backend service
    trigger: service running
    logic: IF the service is ready THEN health answers UP AND every log line is a JSON object
    violation: the container is reported unhealthy
    source: FR1.2
  - id: BR1.7
    statement: Under the test profile a service uses real containers for its stores and never an in-memory substitute
    category: policy
    applies_to: every backend service
    trigger: test run
    logic: IF the active profile is test THEN stores are started as containers for the test
    violation: the test configuration check fails
    source: FR1.2, NFR10

  # Group 2 - correlation and tracing
  - id: BR2.1
    statement: The WebApp creates a new correlation ID for every API call and starts a trace for it
    category: policy
    applies_to: WebApp
    trigger: any API call
    logic: IF the WebApp calls the API THEN it sends a new UUID in X-Correlation-Id and a trace context
    violation: not applicable
    source: FR16.1, Q1, Q2
  - id: BR2.2
    statement: The gateway keeps an incoming correlation ID only when it is a well-formed UUID and otherwise replaces it with a new one
    category: validation
    applies_to: ApiGateway
    trigger: every incoming request
    logic: IF X-Correlation-Id is absent OR not a well-formed UUID THEN the gateway sets a new UUID ELSE it keeps the value
    violation: the malformed value is dropped silently and never logged as received
    source: FR16.1, Q2
  - id: BR2.3
    statement: Every downstream call and every response carry the correlation ID the gateway kept
    category: constraint
    applies_to: ApiGateway, SearchService, IgnavAdapter
    trigger: every hop
    logic: IF a service calls another THEN it forwards X-Correlation-Id unchanged; the gateway echoes it in the response, Problem answers included
    violation: an integration test fails
    source: FR16.1, C8
  - id: BR2.4
    statement: Every log line written while handling a request carries its correlation ID and trace ID
    category: constraint
    applies_to: ApiGateway, SearchService, IgnavAdapter
    trigger: logging during a request
    logic: IF a log line belongs to a request THEN it includes correlationId and traceId fields
    violation: a log test fails
    source: FR16.2, NFR11
  - id: BR2.5
    statement: One trace covers the browser call, the gateway, the search service and the adapter, and every span carries the correlation ID as an attribute
    category: constraint
    applies_to: WebApp, ApiGateway, SearchService, IgnavAdapter
    trigger: a search from S0 with the observability profile on
    logic: IF the browser sends a trace context THEN every service continues that trace AND adds the attribute correlation.id
    violation: the end-to-end trace check fails
    source: FR16.2, NFR11, Q1
  - id: BR2.6
    statement: A failed browser span export never changes what the page shows or does
    category: policy
    applies_to: WebApp
    trigger: span export fails or the Collector is absent
    logic: IF the export fails THEN it is dropped without retry storms and without any user-visible message
    violation: not applicable
    source: Q1

  # Group 3 - stub search and the skeleton page
  - id: BR3.1
    statement: "Search flights" on S0 sends the fixed stub search (BOG to MAD, 30 days ahead, 1 adult, economy, USD)
    category: policy
    applies_to: WebApp S0
    trigger: the user presses Search flights
    logic: IF pressed THEN the WebApp sends the StubSearchRequest AND disables the button until the answer arrives
    violation: not applicable
    source: FR1.3
  - id: BR3.2
    statement: A successful stub search shows the number of offers, each offer labelled STUB, and the correlation ID inside the app layout
    category: constraint
    applies_to: WebApp S0
    trigger: a 200 answer
    logic: IF the answer has offers THEN S0 shows "<n> stub offers received.", the offers, and "Correlation ID: <id>"
    violation: the end-to-end test fails
    source: FR1.3, FR1.4
  - id: BR3.3
    statement: The stub search-service returns the adapter's offers in the C1 shape, with status COMPLETE and one IGNAV provider status
    category: calculation
    applies_to: SearchService (stub)
    trigger: POST /api/v1/searches
    logic: IF the adapter answers within 3 s THEN the result has status COMPLETE, provider IGNAV with status OK and the offer count
    violation: a contract test fails
    source: FR1.3, C1, C2
  - id: BR3.4
    statement: When the adapter is down, errors or does not answer within 3 s, the search answers 503 no-provider-available and S0 shows the error text with the correlation ID
    category: policy
    applies_to: SearchService (stub), WebApp S0
    trigger: adapter failure or timeout
    logic: IF the adapter call fails or takes over 3 s THEN the answer is 503 /problems/no-provider-available AND S0 shows "The search service did not answer. Correlation ID: <id>" AND the trace marks the failed hop as an error
    violation: the end-to-end test fails
    source: FR1.6, C1
  - id: BR3.5
    statement: The gateway and the Collector accept cross-origin calls only from the frontend origin
    category: authorization
    applies_to: ApiGateway, OpenTelemetry Collector
    trigger: a cross-origin request
    logic: IF the Origin is not the configured frontend origin THEN the preflight is refused and no CORS allow header is sent
    violation: the browser blocks the call
    source: FR1.4, Q1
  - id: BR3.6
    statement: The app layout footer always reads "Demo project. Test data only. No real tickets or payments."
    category: constraint
    applies_to: WebApp shell
    trigger: every page
    logic: IF any page renders THEN the footer shows the exact text
    violation: a component test fails
    source: FR1.3
  - id: BR3.7
    statement: The header shows no "My bookings" or "Sign in" until phase 3 delivers them
    category: policy
    applies_to: WebApp shell
    trigger: every page in phases 0 to 2
    logic: IF the booking features are not delivered THEN both header entries are absent
    violation: a component test fails
    source: Q3

  # Group 4 - checks before merge
  - id: BR4.1
    statement: A pull request runs only the workflows of the folders it changes, plus the secret scan
    category: policy
    applies_to: CI
    trigger: pull request
    logic: IF a pull request changes one service folder THEN only that service's workflow and the secret scan run
    violation: not applicable
    source: FR1.5
  - id: BR4.2
    statement: Anything that looks like a secret fails the secret scan and blocks the merge
    category: authorization
    applies_to: CI
    trigger: pull request
    logic: IF the scan finds a secret pattern THEN the check fails AND the merge is blocked
    violation: merge blocked
    source: NFR9
  - id: BR4.3
    statement: A service fails CI when its domain-layer line coverage is below 80% or its overall line coverage is below 70%
    category: constraint
    applies_to: every backend service
    trigger: CI build
    logic: IF domain coverage < 80% OR overall coverage < 70% THEN the coverage check fails
    violation: merge blocked
    source: NFR10
  - id: BR4.4
    statement: A blocking static-analysis issue, or a critical image or dependency finding, blocks the merge
    category: constraint
    applies_to: CI
    trigger: CI build
    logic: IF static analysis reports a blocking issue OR the image scan or dependency check reports a critical finding THEN the check fails
    violation: merge blocked
    source: NFR12
```

## Rules summary

| ID | Rule | Category |
| --- | --- | --- |
| BR1.1 | Core stack healthy within 3 minutes | constraint |
| BR1.2 | Observability containers only in their profile | policy |
| BR1.3 | Heap cap 384 MB per service | constraint |
| BR1.4 | README per service | policy |
| BR1.5 | Domain independent of framework and adapters | constraint |
| BR1.6 | Health UP and JSON logs | constraint |
| BR1.7 | Real containers under the test profile | policy |
| BR2.1 | WebApp makes a correlation ID and trace per call | policy |
| BR2.2 | Gateway keeps only a well-formed UUID | validation |
| BR2.3 | Correlation ID forwarded and echoed | constraint |
| BR2.4 | Correlation and trace IDs in every log line | constraint |
| BR2.5 | One trace from browser to adapter | constraint |
| BR2.6 | Span export failure is silent | policy |
| BR3.1 | Fixed stub search on S0 | policy |
| BR3.2 | Stub offers and correlation ID shown | constraint |
| BR3.3 | Stub answer in the C1 shape | calculation |
| BR3.4 | Adapter failure gives 503 and the S0 error text | policy |
| BR3.5 | CORS for the frontend origin only | authorization |
| BR3.6 | Footer text | constraint |
| BR3.7 | Booking header entries hidden until phase 3 | policy |
| BR4.1 | Path-filtered workflows plus secret scan | policy |
| BR4.2 | Secret scan blocks the merge | authorization |
| BR4.3 | Coverage floors 80% domain, 70% overall | constraint |
| BR4.4 | Static analysis and scans block the merge | constraint |
