# Intent Capture & Framing - Questions

## Sources

- [desc] Initial description: "Build the SkyRoute MVP: phases 0 to 3 of docs/07-backlog.md (foundation, search with one real provider, multi-provider comparison, and full booking on SkyRoute Air). The product, architecture, providers, contracts, flows, non-functional requirements and conventions are already defined in docs/ and the ADRs: use them as the primary input instead of re-asking what they answer. Deliver phase 0 first as the walking skeleton. Phases 4 and 5 are out of scope for this intent."
- [scope] Workflow-selected scope: `mvp`.
- [memory:M1] `aidlc/spaces/default/memory/project.md#Project Context`: "SkyRoute is a flight comparison and booking platform: Java/Spring Boot microservices, an Angular frontend and an AWS deployment. It is a personal portfolio project; it never sells real tickets or processes real payments."
- [memory:M2] `aidlc/spaces/default/memory/project.md#Walking Skeleton`: "The first walking skeleton must run end to end with Docker Compose: Angular frontend, `api-gateway`, `search-service` and one provider adapter (`provider-ignav`, backed by WireMock in tests), with the correlation ID visible in the trace."

---

## Q1. What your documents already answer

Your request asks me to take the answers already written in `docs/` rather than ask them again. These are the answers I read there. Confirm them as a whole, or say which need changing.

- **Business problem being solved**: travelers have to check several sites to compare flight prices; SkyRoute queries several providers at the same time, shows their offers in one unified view, and supports booking. It combines metasearch (redirect to real airlines and agencies) with a booking engine on the simulated airline SkyRoute Air. (`docs/01-vision-and-scope.md`: "queries several providers at the same time, presents their offers in a unified view and supports booking")
- **Why this initiative exists (trigger)**: it is a personal portfolio project whose goals are to build a microservices system end to end with Java and Spring Boot, solve real distributed-systems problems (parallel calls, partial failures, caching, concurrency, eventual consistency, sagas), deliver backend and frontend together at the end of every phase, and follow an AI-assisted process with explicit human review. (`docs/01-vision-and-scope.md`, "Project goals"; `project.md`: "It is a personal portfolio project")
- **Target users for this MVP**: the anonymous traveler (search flights, compare prices across providers, go to checkout) and the registered traveler (book on SkyRoute Air and manage bookings). Price alerts for registered travelers belong to phase 4. (`docs/01-vision-and-scope.md`, "Users")
- **What the MVP includes (phases 0 to 3)**: repository foundation and local environment; one-way and round-trip search with passenger mix and cabin class; airport autocomplete; parallel queries to several providers with partial results when one fails; normalization, de-duplication and cross-provider comparison; filters and sorting; redirect to checkout for real providers; full booking on SkyRoute Air (seat map, 10-minute hold, simulated payment, confirmation, cancellation); sign-up and sign-in; "My bookings". (`docs/01-vision-and-scope.md`, "In scope - MVP"; `docs/07-backlog.md`, phases 0 to 3)
- **What the MVP leaves out**: phases 4 and 5 (email notifications, Duffel booking, price alerts, AWS deployment with Terraform and full CI/CD, provider administration dashboard); real ticket sales and real payments; hotels, cars and other travel products; native mobile apps; loyalty programs, real ticket changes and refunds. (`docs/01-vision-and-scope.md`, "Out of scope" and "after the MVP"; your request: "Phases 4 and 5 are out of scope")
- **Success criteria that apply to this MVP**: zero double bookings of the same seat under concurrent load (the 50-thread test); at least 80% test coverage of the domain layer of every service; search responds in under 5 seconds at p95 even when one provider fails; every phase ends with a working demo (phase 1: search BOG to MAD with real prices; phase 2: the same route compared across providers, still working with one provider stopped; phase 3: book a seat and get a conflict when another session tries the same seat). The "public demo deployed on AWS" criterion belongs to phase 5. (`docs/01-vision-and-scope.md`, "Success criteria"; `docs/07-backlog.md`, phase demos)
- **Time budget**: roughly 10 to 12 hours of work per week; phases 0 to 3 are estimated at 1 + 2 + 2 + 3 = 8 weeks. (`docs/07-backlog.md`)
- **Delivery order**: phase 0 first, delivered as the walking skeleton (Angular frontend, `api-gateway`, `search-service` and `provider-ignav` running end to end with Docker Compose, correlation ID visible in the trace). (your request; `project.md`, "Walking Skeleton")

A. All correct
B. Some need changing (say which and how)
X. Other (please specify)

[Answer]: A. All correct

## Q2. [Product owner] The search-speed target with three providers

The success criterion says "search across 4 providers responds in under 5 seconds (p95)", but the fourth provider (Duffel) arrives only in phase 4, so this MVP has three: Ignav, SerpApi Google Flights and SkyRoute Air. How should this MVP be judged against that target?

A. Measure the same target (p95 under 5 seconds, even with one provider failing) with the three MVP providers
B. Keep the target as written and check it only once Duffel arrives in phase 4
C. Use a different target for the MVP (say which)
D. Not yet defined
X. Other (please specify)

[Answer]: A. Measure the same target (p95 under 5 seconds, even with one provider failing) with the three MVP providers

## Q3. [Product owner] The administrator user

`docs/01-vision-and-scope.md` lists an "Administrator (phase 2)" who monitors provider status, quota usage and metrics, while the same document places the "provider administration dashboard" after the MVP. Phase 2 of the backlog only shows provider status inside the search results (F2-9). What does this MVP give the administrator?

A. Nothing dedicated: provider status in the search results (F2-9) plus Grafana and Prometheus dashboards in the local environment are enough
B. A small admin view of provider status and quota usage in this MVP
C. Not applicable: the administrator is not a user of this MVP at all
D. Not yet defined
X. Other (please specify)

[Answer]: A. Nothing dedicated: provider status in the search results (F2-9) plus Grafana and Prometheus dashboards in the local environment are enough

## Q4. [Product owner] Who has a stake in this project (select all that apply)

The docs describe the product's users but not the people around the project. Besides you as the builder, who cares about the result and what do they look for?

A. Only me: I build it, decide it and judge it
B. Recruiters or hiring managers who will look at the repository, README and demos
C. Technical reviewers (mentors, peers, interviewers) who will read the code, ADRs and AI-DLC records
D. None beyond the above / Not identified
X. Other (please specify)

[Answer]: A. Only me: I build it, decide it and judge it

## Q5. [Product owner] Who decides scope and priority

When a trade-off comes up (cutting a feature to stay on schedule, reordering stories), who makes the call, and does anyone influence it?

A. I decide alone
B. I decide, with input from the reviewers chosen in Q4
C. Someone else decides (say who)
D. Not yet defined
X. Other (please specify)

[Answer]: A. I decide alone (settled by the Q4 answer: "I build it, decide it and judge it")

## Q6. [Product owner] How progress is communicated

Is there any reporting expected while the MVP is built?

A. None beyond the pull requests (which list the AI-generated parts) and the AI-DLC records
B. A demo at the end of each phase (the phase demos in the backlog), plus pull requests
C. Regular written progress notes (for example weekly), plus pull requests
D. Not applicable
X. Other (please specify)

[Answer]: B. A demo at the end of each phase (the phase demos in the backlog), plus pull requests

## Q7. [Product owner] Anything else this first version should not do

Phases 4 and 5 and the out-of-scope list above are already excluded. Is there anything else the MVP should deliberately leave out to fit the 8-week budget?

A. Nothing more: deliver phases 0 to 3 as written in the backlog
B. Allow trimming "should have" items (for example the chaos mode or the provider status indicator) if a phase runs over, decided at that phase's review
C. Name specific items to drop now (say which)
D. None / Not yet defined
X. Other (please specify)

[Answer]: X. Allow trimming at each phase review if a phase runs over, decided at that review. Protected (never dropped): chaos mode and the provider status indicator (they prove the resilience criterion), the 50-thread seat concurrency test, idempotency, the transactional outbox, and the partial-results behavior. Candidates to trim if needed: the "Best" score tag (keep Cheapest and Fastest), some secondary filters, a static airport list instead of the full open dataset, and limiting Playwright to the main booking flow.

## Q8. [Product owner] The phase 0 demo

Every phase ends with a working demo (Q6), but the backlog names demos only for phases 1 to 3. What does the phase 0 demo show?

A. The walking skeleton running end to end locally, with the correlation ID visible in the trace
B. No demo for phase 0
C. Not yet defined
X. Other (please specify)

[Answer]: X. `docker compose up` starts the stack, the Angular page reaches search-service through the api-gateway (provider-ignav backed by WireMock), the same correlation ID is visible end to end in Jaeger, and CI runs green on GitHub.

## Q9. [Product owner] When a phase counts as running over

Scope may be trimmed at a phase review if that phase runs over (Q7). What makes a phase count as running over?

A. Any overrun past its estimate
B. Overrunning its estimate by more than one week
C. The owner judges it at each review, with no fixed threshold
D. Not yet defined
X. Other (please specify)

[Answer]: X. A phase counts as running over when it exceeds its estimate by more than one week. Trims are decided by the owner at that phase's review.

## Consolidated Summary Confirmation

- The answers drawn from `docs/` (problem, portfolio trigger, the two traveler users, phases 0 to 3 in scope, the exclusions, the success criteria, the 8-week budget, phase 0 first as the walking skeleton) are all correct.
- The search-speed target applies to the MVP with its three providers: p95 under 5 seconds, even with one provider failing.
- The administrator gets nothing dedicated in this MVP: provider status in the search results plus local Grafana and Prometheus dashboards.
- You are the only stakeholder: you build, decide and judge the project.
- You decide scope and priority alone.
- Progress is shown through a demo at the end of each phase plus pull requests.
- Scope may be trimmed at a phase review if that phase runs over. Never dropped: chaos mode, the provider status indicator, the 50-thread seat test, idempotency, the transactional outbox and partial results. Trim candidates: the "Best" tag, some secondary filters, a static airport list, Playwright limited to the main booking flow.
- The phase 0 demo: `docker compose up` starts the stack, the Angular page reaches search-service through the api-gateway (provider-ignav backed by WireMock), the same correlation ID is visible end to end in Jaeger, and CI runs green on GitHub.
- A phase counts as running over when it exceeds its estimate by more than one week; you decide trims at that phase's review.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
